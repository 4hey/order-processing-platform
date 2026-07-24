# ADR 001: Represent order state facts as domain events

## Status

Accepted

## Context

Ordering Context の `Order` 集約では、注文受付、商品確保結果の反映、支払い確認結果の反映、注文成立、注文取消を扱う。

注文成立後には顧客通知が必要になる。
また、支払い確認失敗により注文が取消された場合には、確保済み商品の解放が必要になる。

これらの後続処理を表現する方法として、以下の選択肢がある。

- `CustomerNotificationRequired` や `ReservedItemsReleaseRequired` を `Order` 集約のドメインイベントとして発生させる
- `OrderConfirmed` や `OrderCancelled` のような注文状態の変化を表す事実を発生させ、後続処理側で必要な処理を判断する

## Decision

`Order` 集約のドメインイベントは、注文状態の変化により発生した業務上の事実として表現する。

そのため、`Order` 集約は以下のような後続処理要求をドメインイベントとして直接発生させない。

- `CustomerNotificationRequired`
- `ReservedItemsReleaseRequired`

注文成立時は `OrderConfirmed` を発生させる。
注文取消時は `OrderCancelled` を発生させる。

顧客通知や在庫解放が必要かどうかは、`OrderConfirmed` または `OrderCancelled` を購読する application / messaging / simulator 側で判断する。

## Consequences

`Order` 集約は、注文状態の正本を管理する責務に集中できる。

通知や在庫解放の処理状況は、`Order` 集約の状態に含めない。

例えば、支払い確認失敗により注文が `CANCELLED` になった場合、`OrderCancelled` が発生する。
Inventory 側は `OrderCancelled.cancellationReason == PAYMENT_FAILED` を見て、確保済み商品の解放を判断する。

通知失敗や在庫解放失敗が発生しても、`Order` 集約の状態は変更しない。
これらは後続処理または運用者向け Query Model / Inspection View で扱う。