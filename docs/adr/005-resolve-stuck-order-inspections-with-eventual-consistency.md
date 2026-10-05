# ADR 005: Resolve stuck order inspections with eventual consistency

## Status

Accepted

## Context

Ordering context では、非同期処理の途中で `Order` が一定時間以上、中間状態に留まっている場合、運用上の問題として `STUCK_ORDER` の Inspection View を記録する。

対象となる状態は以下である。

```text
AWAITING_INVENTORY_RESERVATION
AWAITING_PAYMENT_CONFIRMATION
```

`STUCK_ORDER` は `Order` 集約のドメイン状態ではない。

注文状態の正本は `orders` であり、`STUCK_ORDER` は、非同期処理が進行していないことを運用者向けに観測した結果として `order_inspection_views` に保存する。

一方、`STUCK_ORDER` を検出した後に Inventory / Payment result message が処理されると、`Order` は検出時の status から次の status へ遷移する。

このとき、過去に記録された `STUCK_ORDER` Inspection View をどのタイミングで解決済みにするかを決める必要がある。

一つの方法は、Inventory / Payment result handling において `Order` の状態を更新すると同時に、対応する `STUCK_ORDER` Inspection View を検索して `resolved = true` に更新する方法である。

しかし、この方法では、注文状態を更新する Application Service が Inspection View の lifecycle まで知る必要がある。

`STUCK_ORDER` は業務状態ではなく運用上の観測結果であるため、Order の状態遷移処理と Inspection View の解決処理を直接結合しない方針とする。

また、StuckOrderDetector は、既存の `STUCK_ORDER` の resolution と、新しい stuck order の detection の両方を行う必要がある。

これらを 1 transaction とした場合、新規 detection 側で persistence failure が発生すると、それ以前に成功していた resolution まで rollback される。

Resolution と detection は互いに独立して commit 可能な処理であり、一方の失敗によって他方を rollback する必要はない。

## Decision

`STUCK_ORDER` は結果整合性で解決する。

Order 更新処理では、既存の `STUCK_ORDER` Inspection View を同期的に解決しない。

代わりに、後続の `StuckOrderDetector` 実行時に現在の `Order` status と Inspection View に記録された検出時 status を比較する。

現在の `Order` status が検出時の status と異なる場合、その `STUCK_ORDER` は解決可能と判断する。

```text
Inspection.orderStatus != current Order.status
  -> resolved = true
  -> resolvedAt = detector execution time
```

`StuckOrderDetector` 自体は transaction boundary を持たず、orchestration のみを担当する。

Resolution と新規 detection は、それぞれ別の application component とする。

```text
StuckOrderDetector
  -> StuckOrderResolutionProcessor
  -> StuckOrderDetectionProcessor
```

`StuckOrderResolutionProcessor` は、解決可能な未解決 `STUCK_ORDER` を batch 取得し、`resolved = true` と `resolvedAt` を保存する。

`StuckOrderDetectionProcessor` は、対象 status に一定時間以上留まり、同じ Order / status に対する未解決 `STUCK_ORDER` が存在しない Order を batch 取得し、新しい Inspection View を保存する。

処理順序は resolution を先、detection を後とする。

```text
StuckOrderDetector.detect()

  -> StuckOrderResolutionProcessor
     BEGIN
     解決可能な STUCK_ORDER を取得
     resolved = true
     resolvedAt を設定
     COMMIT

  -> StuckOrderDetectionProcessor
     BEGIN
     stuck order candidates を取得
     OrderInspectionView を作成
     保存
     COMMIT
```

Resolution と detection は、それぞれ独立した transaction とする。

そのため、resolution が commit した後に detection が失敗しても、resolution の更新は rollback しない。

また、Order 更新と `STUCK_ORDER` resolution の間で厳密な同期は取らない。

Order が進行した直後から次回 StuckOrderDetector 実行までの間、過去の未解決 `STUCK_ORDER` が一時的に残ることを許容する。

後続の Detector 実行によって現在の Order status を確認し、解決可能な Inspection Viewを `resolved` へ収束させる。

## Consequences

Order の状態遷移処理は、`STUCK_ORDER` Inspection View の lifecycle を知る必要がない。

Inventory / Payment result handling は、Order の業務状態変更、OutboxMessage、ProcessedMessage など、そのユースケース本来の責務に集中できる。

Inspection View の resolution は StuckOrderDetector 側に閉じる。

そのため、`STUCK_ORDER` が Order のドメイン状態ではなく、運用上の観測結果であることを構造上も維持できる。

一方で、Order の状態が進行した後も、次回 Detector 実行までは古い未解決 `STUCK_ORDER` が一時的に存在する。

この一時的不整合は許容する。

`orders` が注文状態の正本であり、`order_inspection_views` は運用上の Inspection View であるため、両者を常に同期的に一致させる必要はない。

Resolution と detection を別 transaction にすることで、一方の failure が他方へ伝播することを防げる。

例えば、resolution が成功した後、新規 STUCK_ORDER の保存で database failure が発生した場合は以下となる。

```text
Resolution
  resolved = true
  commit success

Detection
  new STUCK_ORDER save
  database failure
  rollback detection only
```

この場合、すでに解決した Inspection View は再び unresolved には戻らない。

一方で、1回の Detector 実行全体に対する atomicity は持たない。

resolution は成功し、detection は失敗するという部分成功を許容する。

これは、resolution と detection が独立した運用処理であり、両方を同一 transaction で成功させる必要がないためである。

## Alternatives considered

### Order 更新時に STUCK_ORDER を同期的に解決する

Inventory / Payment result handling において Order の status を更新すると同時に、対応する未解決 `STUCK_ORDER` を検索し、`resolved = true` に更新する案。

この方法では、Order 状態の変更と Inspection View の解決を同一 transaction にできるため、両者の状態を即時に一致させられる。

しかし、`STUCK_ORDER` は Order のドメイン状態ではなく、運用上の観測結果である。

Order を更新する Application Service が `STUCK_ORDER` の存在や解決条件まで知ると、業務状態遷移と運用上の Inspection lifecycle が結合する。

そのため、この案は採用しない。

### StuckOrderDetector 全体を 1 transaction にする

resolution と新規 detection を、`StuckOrderDetector.detect()` 全体の 1 transaction として実行する構成は transaction boundary が単純になる。

しかし、新規 detection の保存で failure が発生した場合、それ以前に行った resolution まで rollback される。

resolution と detection は独立して成功可能であり、新規 issue の検出失敗を理由に、すでに確認できた issue の解決を取り消す必要はない。

そのため、この案は採用しない。

### STUCK_ORDER を解決せず履歴として残し続ける

`STUCK_ORDER` を検出時点の履歴としてのみ保存し、`resolved` を更新しない案。

この方法では resolution 処理自体が不要になる。

しかし、運用者が現在も対応が必要な issue と、すでに注文処理が進行した過去の issue を区別できない。

Inspection View は未解決の運用問題を確認する目的も持つため、現在の Order 状態に基づいて解決済みへ収束させる。

そのため、この案は採用しない。