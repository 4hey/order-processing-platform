# ADR 007: Support multi-instance StuckOrderDetector with row locking

## Status

Accepted

## Context

Ordering context では、非同期処理の途中で `Order` が一定時間以上、中間状態に留まっている場合、`StuckOrderDetector` が運用上の問題として `STUCK_ORDER` Inspection View を記録する。

対象となる状態は以下である。

```text
AWAITING_INVENTORY_RESERVATION
AWAITING_PAYMENT_CONFIRMATION
```

また、過去に記録された未解決 `STUCK_ORDER` について、現在の `Order` status が検出時の status から変化している場合は、後続の `StuckOrderDetector` 実行時に解決済みへ更新する。

既存設計では、`StuckOrderDetector` 自体は transaction boundary を持たず、解決処理と新規検出処理をそれぞれ独立した processor と transaction に分離している。

```text
StuckOrderDetector
  -> StuckOrderResolutionProcessor
  -> StuckOrderDetectionProcessor
```

この transaction boundary と、`STUCK_ORDER` を結果整合性で解決する方針は ADR 005 で定義している。

一方、application を複数 instance で実行する場合、複数の `StuckOrderDetector` が同じタイミングで実行される可能性がある。

解決処理では、複数 instance が同じ未解決 `STUCK_ORDER` Inspection View を同時に取得し、同じ issue を重複して解決しようとする可能性がある。

```text
instance A
  inspection X を解決候補として取得

instance B
  inspection X を解決候補として取得

instance A
  inspection X を resolved に更新

instance B
  inspection X を resolved に更新
```

検出処理では、複数 instance が同じ stuck Order を同時に検出候補として取得し、それぞれ `STUCK_ORDER` Inspection View を作成しようとする可能性がある。

```text
instance A
  order X を検出候補として取得

instance B
  order X を検出候補として取得

instance A
  STUCK_ORDER を作成

instance B
  同じ Order / status に対する STUCK_ORDER を作成しようとする
```

`order_inspection_views` には、同じ未解決 issue の重複作成を防ぐ partial unique index が存在する。

```text
(issue_type, issue_key)
WHERE resolved = false
```

そのため、検出処理での重複 insert は最終的には database 制約でも防止できる。

しかし、multi-instance 実行時の通常フローとして一意制約違反に依存するのではなく、各 instance が異なる候補を処理できるようにする。

また、OutboxPublisher の multi-instance 対応では、RabbitMQ publish という transaction 外の external I/O を含むため、行ロックを処理完了まで保持せず、`PROCESSING` status、stale recovery、processing token による fencing を導入している。

StuckOrderDetector の解決処理と検出処理は、いずれも database 内の候補取得と update / insert のみで完結し、external I/O を含まない。

そのため、OutboxPublisher と同じ processing state や processing token を導入する必要はない。

## Decision

StuckOrderDetector の multi-instance 実行には、PostgreSQL の `FOR UPDATE SKIP LOCKED` を使用する。

既存の transaction boundary は変更しない。

```text
StuckOrderDetector
  -> StuckOrderResolutionProcessor   transaction
  -> StuckOrderDetectionProcessor    transaction
```

`StuckOrderDetector` 自体は引き続き transaction boundary を持たず、orchestration のみを担当する。

### 解決処理

`StuckOrderResolutionProcessor` は、解決可能な未解決 `STUCK_ORDER` Inspection View を transaction 内で取得する。

解決候補の取得には `FOR UPDATE SKIP LOCKED` を使用する。

行ロックの対象は `order_inspection_views` の候補行とする。

```text
BEGIN

解決可能な STUCK_ORDER Inspection View を
FOR UPDATE SKIP LOCKED
LIMIT N
で取得

resolved = true
resolvedAt = detector execution time

SAVE

COMMIT
```

これにより、複数 instance が同時に解決処理を実行しても、ある instance が行ロックを保持している Inspection View は他 instance からスキップされる。

各 instance は、他 instance が処理中ではない別の Inspection View を処理できる。

解決候補の判定では、Inspection View に記録された検出時の `order_status` と現在の `orders.status` を比較する。

現在の Order status が検出時の status と異なる場合、その `STUCK_ORDER` を解決可能と判断する。

`orders` は解決条件を判定するために参照するが、解決処理の claim 対象は `order_inspection_views` とする。

### 検出処理

`StuckOrderDetectionProcessor` は、stuck Order の検出候補を transaction 内で取得する。

検出候補の取得には `FOR UPDATE SKIP LOCKED` を使用する。

行ロックの対象は `orders` の候補行とする。

```text
BEGIN

stuck Order の検出候補を
FOR UPDATE SKIP LOCKED
LIMIT N
で取得

各 Order について
STUCK_ORDER Inspection View を作成

SAVE

COMMIT
```

検出候補は以下を満たす Order とする。

```text
status が検出対象
AND status_changed_at < cutoff
AND 同じ Order / status に対する unresolved STUCK_ORDER が存在しない
```

新規検出時点では対応する Inspection View がまだ存在しない可能性があるため、候補である `orders` 行をロックする。

これにより、複数 instance が同時に検出処理を実行しても、ある instance が処理中の Order は他 instance から skip される。

また、検出処理の transaction が `orders` 行のロックを保持している間に、Inventory / Payment result handling が同じ Order を更新しようとした場合、その更新は行ロックの解放まで database 上で待機する。

検出処理の transaction は候補取得と Inspection View の作成のみであり、external I/O を含まない短い transaction とする。

### 行ロック方式

`FOR UPDATE SKIP LOCKED` は Infrastructure 層の persistence 実装詳細とする。

Application Port は以下のような処理上の取得操作のみを表現し、ロック方式を公開しない。

```text
OrderRepository.findStuckOrderCandidates(...)

OrderInspectionRepository.findResolvableStuckOrders(...)
```

Application 層には `FOR UPDATE`、`SKIP LOCKED`、JPA 固有のロック API を露出させない。

また、ロック中の行が batch size を消費しないよう、候補取得 query 自体に `LIMIT` と `FOR UPDATE SKIP LOCKED` を適用する。

## Consequences

StuckOrderDetector を複数 application instance から同時に実行できる。

解決処理では、同じ未解決 `STUCK_ORDER` Inspection View を複数 instance が同時に処理することを防げる。

検出処理では、同じ Order を複数 instance が同時に stuck Order の検出候補として処理することを防げる。

`SKIP LOCKED` により、ある instance が候補行を処理中でも、他 instance はその行の解放を待たず、別の候補を処理できる。

そのため、複数 instance 間で batch processing を分散できる。

解決処理と検出処理はいずれも database transaction 内で完結するため、候補行のロックを commit まで保持する。

RabbitMQ などの external I/O を含まないため、OutboxPublisher のような `PROCESSING` status、stale recovery、processing token による fencing は必要ない。

また、StuckOrderDetector 自体の transaction boundary は変更しない。

解決処理と検出処理は引き続き独立した transaction とするため、一方の失敗が他方の transaction を rollback することはない。

```text
解決処理
  commit success

検出処理
  database failure
  rollback detection only
```

検出処理が `orders` 行のロックを保持している間、同じ Order を更新する result handling は一時的に待機する可能性がある。

一方、検出処理の transaction は候補取得と Inspection View の保存だけで完結するため、行ロックの保持時間は短い。

また、検出処理が Order status を基準として `STUCK_ORDER` を作成している途中に、同じ Order の status が変更されることを防げる。

`order_inspection_views` の unresolved issue unique constraint は引き続き保持する。

`FOR UPDATE SKIP LOCKED` が通常の重複処理を防止し、unique constraint は同じ未解決 issue の重複永続化に対する database-level invariant として機能する。

## Alternatives considered

### 分散ロックを使用する

StuckOrderDetector 全体について、分散ロック、ShedLock、leader election などを使用し、同時に 1 instance だけが Detector を実行する案。

この方法では、複数 instance が同時に同じ候補を処理することを防げる。

しかし、Detector 全体を single active instance に制限することになり、database 上で独立して処理可能な候補まで直列化される。

解決処理と検出処理は database の行単位で競合制御できるため、Detector 全体の分散ロックは不要である。

そのため、この案は採用しない。

### Unique constraint violation によって検出処理の重複を防ぐ

複数 instance が同じ Order を候補として取得することを許容し、`order_inspection_views` の unresolved issue unique constraint によって重複 insert を防ぐ案。

この方法でも database 上の重複レコード自体は防止できる。

しかし、通常の multi-instance 実行で複数 instance が同じ候補を処理し、一方が constraint violation になることを前提とすることになる。

また、候補 batch を複数 instance 間で効率的に分担できない。

そのため、候補取得自体を `FOR UPDATE SKIP LOCKED` で排他的に行う。

unique constraint は防御的な database invariant として維持する。
