# Application Design

## 1. 目的

この文書は、Ordering Context のドメインモデルを、アプリケーション層のユースケース、トランザクション境界、Outbox、RabbitMQ、受信側冪等性、楽観ロック、運用者向け Inspection View に接続するための設計を定義する。

`domain-design.md` では、`Order` 集約の状態遷移、不変条件、ドメインイベントを定義した。

本書では、それらを利用して、以下をどのように実行するかを扱う。

- 注文作成
- 商品確保結果の反映
- 支払い確認結果の反映
- 配送対象 DomainEvent の Outbox 保存
- RabbitMQ への非同期配送
- 外部結果メッセージの重複検出
- 外部結果メッセージの矛盾検出
- invalid message の記録
- 同一 `Order` に対する並行更新の制御
- stuck order の検出
- Query Model / Inspection View への記録
- 後続処理へのイベント接続

## 2. 対象範囲

本書で扱うものは以下である。

- Application Service の責務
- Application Component の責務
- Repository interface
- OrderIdGenerator
- OutboxMessageIdGenerator
- OrderInspectionIdGenerator
- OutboxProcessingTokenGenerator
- OutboxMessage
- OutboxMessageMapper
- OutboxPayloadSerializer
- OutboxPublisher
- OutboxMessageProcessingStartProcessor
- OutboxMessagePublishProcessor
- StaleOutboxMessageRecoveryProcessor
- RabbitMQ Listener
- Result Handler
- OptimisticLockRetryExecutor
- ProcessedMessage
- 受信側冪等性
- トランザクション境界
- 外部結果の扱い
- Query Model / Inspection View の更新契機
- StuckOrderDetector
- 後続処理へのイベント接続
- 後続処理失敗の将来拡張方針

本書では以下を詳細には扱わない。

- REST API の endpoint 設計
- DB テーブルの詳細定義
- RabbitMQ の exchange / queue / routing key の詳細
- Spring Data JPA の mapping 詳細
- Docker Compose の詳細
- 運用者向け確認画面

REST API の仕様は `docs/openapi.yaml` に記載する。
DB テーブル設計と Query Model / Inspection View の属性は `docs/database-design.md` に記載する。
RabbitMQ の exchange / queue / routing key、Spring Data JPA の mapping、Docker Compose の詳細は実装時に必要な範囲で扱う。

## 3. 前提

本プロジェクトは、注文処理を題材としたバックエンドポートフォリオである。

Ordering Context は、本プロジェクトの中心となる実装対象である。
Ordering Context では、注文作成、商品確保結果の反映、支払い確認結果の反映、Outbox 保存、受信側冪等性、楽観ロックによる並行更新制御、Inspection View への異常記録を実装する。

Inventory、Payment、Notification は、本格的な独立サービスとしては実装しない。
初期実装では、単一 Spring Boot アプリケーション内の simulator module として配置する。

ただし、Ordering Context から Inventory / Payment / Notification の処理を直接呼び出さない。
Ordering Context は Outbox にイベントを保存し、OutboxPublisher が RabbitMQ に publish する。
Inventory / Payment / Notification simulator は、RabbitMQ の queue を購読して処理する。

```text
Ordering
  -> Outbox
  -> OutboxPublisher
  -> RabbitMQ
  -> Inventory / Payment / Notification simulator
```

この構成は、単一プロセス構成でありながら、境界間の非同期連携、結果整合性、冪等性、再配送、滞留検出、運用者確認を検証するためのものである。

Query Model / Inspection View は、ポートフォリオ上の重要な設計対象として実装する。
ただし、画面 UI は実装しない。
初期実装では、運用者が DB または API から確認できる最小限の Inspection View を実装対象とする。

Inspection View は、`orders` の状態を同期するための非同期 projection ではない。
初期実装では、処理中に検出した問題を、その処理の transaction 内で `order_inspection_views` に保存する。

後続処理の成功・失敗を Ordering Context が直接判定する設計にはしない。
通知や在庫解放などの後続処理結果を Inspection View に反映する場合は、後続処理側 module / BC から結果イベントを返す設計が必要になるため、将来拡張対象とする。

## 4. アプリケーション層の責務

Application Service / Application Component は、Controller、RabbitMQ Listener、Scheduler などの外部入口と、Domain Model / Query Model の間に位置し、ユースケースまたは運用上の処理単位で処理を調整する。

Application Service / Application Component の責務は以下である。

- 必要な集約を Repository から取得する
- `Order` 集約の public method を呼び出す
- 集約から発生した DomainEvent を取得する
- 配送対象 DomainEvent を OutboxMessage に変換する
- Order と OutboxMessage を同一トランザクションで保存する
- 受信メッセージの重複を検出する
- 処理済みメッセージを記録する
- 現在状態と受信結果が矛盾する場合に、注文状態を壊さず Inspection View に記録する
- invalid message を Inspection View に記録する
- stuck order を Inspection View に記録する
- 同一 `Order` に対する並行更新競合を、楽観ロックと再試行制御により扱う

Application Service は以下を行わない。

- RabbitMQ に直接 publish しない
- Inventory / Payment / Notification の具象処理を直接呼ばない
- `Order` 集約の内部状態を直接変更しない
- 通知結果や商品解放結果を `Order` 集約へ反映しない
- 後続処理側 module / BC の失敗を直接判定しない
- メッセージ配送の retry 制御を直接持たない
- 楽観ロック競合の retry loop を transaction 内部に持たない

## 5. 主要な Application Service / Application Component

初期実装では、以下の Application Service を用意する。

```text
CreateOrderService
HandleInventoryReservationResultService
HandlePaymentConfirmationResultService
```

また、外部 result message の処理では、Application Service の外側に handler と retry executor を置く。

```text
InventoryReservationResultHandler
PaymentConfirmationResultHandler
OptimisticLockRetryExecutor
```

Inspection View への記録は、各 Application Service / Application Component から `OrderInspectionRepository` を通じて行う。

```text
OrderInspectionRepository
```

### 5.1 CreateOrderService

`CreateOrderService` は、顧客からの注文作成要求を処理する。

責務は以下である。

- `OrderIdGenerator` で `OrderId` を生成する
- `Order.create(...)` で注文を作成する
- `order.requestInventoryReservation(...)` を呼び出す
- `OrderRepository` で Order を保存する
- `order.pullDomainEvents()` で DomainEvent を取得する
- 配送対象 DomainEvent を OutboxMessage に変換する
- `OutboxMessageRepository` で OutboxMessage を保存する

処理フローは以下である。

```text
CreateOrderService
  -> OrderIdGenerator.generate()
  -> Order.create(...)
  -> order.requestInventoryReservation(...)
  -> OrderRepository.save(order)
  -> order.pullDomainEvents()
  -> OutboxMessageMapper.toOutboxMessages(deliverableEvents)
  -> OutboxMessageRepository.saveAll(outboxMessages)
  -> commit
```

この時点で RabbitMQ への publish は行わない。

RabbitMQ への配送は、commit 後に OutboxPublisher が別処理として行う。

`Order.create(...)` により `OrderReceived` が発生しても、初期実装では OutboxMessage に変換しない。
注文作成ユースケースでは、同一トランザクション内で `InventoryReservationRequired` まで発生させるため、外部 module / simulator への配送対象は `InventoryReservationRequired` とする。

### 5.2 HandleInventoryReservationResultService

`HandleInventoryReservationResultService` は、Inventory Simulator から返ってきた商品確保結果を Ordering Context に反映する。

受信する結果は以下である。

```text
InventoryReservationSucceeded
InventoryReservationFailed
```

責務は以下である。

- 受信メッセージの `messageId` を確認する
- `ProcessedMessageRepository` で処理済みか確認する
- 未処理であれば対象 Order を取得する
- 成功の場合は `order.markItemsReserved(...)` を呼び出す
- 失敗の場合は `order.cancelDueToInventoryShortage(...)` を呼び出す
- Order を保存する
- 発生した DomainEvent のうち、配送対象のものを OutboxMessage として保存する
- `ProcessedMessage` を保存する
- 状態に合わない結果であれば、Order を変更せず `CONFLICTING_MESSAGE` として Inspection View に記録する
- message として処理できない場合は、`INVALID_MESSAGE` として Inspection View に記録する

この Application Service は、1回分の業務処理を1 transaction として実行する。
楽観ロック競合の retry loop はこの Service 内には持たない。

成功時の処理フローは以下である。

```text
InventoryReservationSucceeded
  -> ProcessedMessage を確認
  -> Order を取得
  -> order.markItemsReserved(...)
  -> OrderRepository.save(order)
  -> order.pullDomainEvents()
  -> OutboxMessageMapper.toOutboxMessages(deliverableEvents)
  -> OutboxMessageRepository.saveAll(outboxMessages)
  -> ProcessedMessageRepository.save(...)
  -> commit
```

`order.markItemsReserved(...)` により `ItemsReserved` と `PaymentConfirmationRequired` が発生する場合、初期実装で OutboxMessage に変換するのは `PaymentConfirmationRequired` のみである。
`ItemsReserved` は Ordering Context 内部の状態変化を表す事実であり、外部 module / simulator へ配送する必要がないためである。

失敗時の処理フローは以下である。

```text
InventoryReservationFailed
  -> ProcessedMessage を確認
  -> Order を取得
  -> order.cancelDueToInventoryShortage(...)
  -> OrderRepository.save(order)
  -> order.pullDomainEvents()
  -> OutboxMessageMapper.toOutboxMessages(deliverableEvents)
  -> OutboxMessageRepository.saveAll(outboxMessages)
  -> ProcessedMessageRepository.save(...)
  -> commit
```

`Order` 集約が受け入れられない状態で商品確保結果を受けた場合、注文状態は変更しない。

この場合、Application Service は `CONFLICTING_MESSAGE` として Inspection View に記録する。

### 5.3 HandlePaymentConfirmationResultService

`HandlePaymentConfirmationResultService` は、Payment Simulator から返ってきた支払い確認結果を Ordering Context に反映する。

受信する結果は以下である。

```text
PaymentConfirmationSucceeded
PaymentConfirmationFailed
```

責務は以下である。

- 受信メッセージの `messageId` を確認する
- `ProcessedMessageRepository` で処理済みか確認する
- 未処理であれば対象 Order を取得する
- 成功の場合は `order.confirmPayment(...)` を呼び出す
- 失敗の場合は `order.cancelDueToPaymentFailure(...)` を呼び出す
- Order を保存する
- 発生した DomainEvent のうち、配送対象のものを OutboxMessage として保存する
- `ProcessedMessage` を保存する
- 状態に合わない結果であれば、Order を変更せず `CONFLICTING_MESSAGE` として Inspection View に記録する
- message として処理できない場合は、`INVALID_MESSAGE` として Inspection View に記録する

この Application Service は、1回分の業務処理を1 transaction として実行する。
楽観ロック競合の retry loop はこの Service 内には持たない。

成功時の処理フローは以下である。

```text
PaymentConfirmationSucceeded
  -> ProcessedMessage を確認
  -> Order を取得
  -> order.confirmPayment(...)
  -> OrderRepository.save(order)
  -> order.pullDomainEvents()
  -> OutboxMessageMapper.toOutboxMessages(deliverableEvents)
  -> OutboxMessageRepository.saveAll(outboxMessages)
  -> ProcessedMessageRepository.save(...)
  -> commit
```

失敗時の処理フローは以下である。

```text
PaymentConfirmationFailed
  -> ProcessedMessage を確認
  -> Order を取得
  -> order.cancelDueToPaymentFailure(...)
  -> OrderRepository.save(order)
  -> order.pullDomainEvents()
  -> OutboxMessageMapper.toOutboxMessages(deliverableEvents)
  -> OutboxMessageRepository.saveAll(outboxMessages)
  -> ProcessedMessageRepository.save(...)
  -> commit
```

支払い確認失敗により注文が取消された場合、`OrderCancelled` が発生する。

在庫解放や顧客通知は、`Order` 集約から直接要求しない。

`OrderCancelled` を RabbitMQ に publish し、Notification Simulator が後続処理を判断する。
将来、Inventory module に在庫予約状態と在庫解放処理を導入する場合は、Inventory 側も `OrderCancelled` を購読して補償処理を判断する。

### 5.4 Result Handler

`InventoryReservationResultHandler` と `PaymentConfirmationResultHandler` は、RabbitMQ Listener から呼び出される application component である。

Result Handler は、楽観ロック競合時の retry 制御を `OptimisticLockRetryExecutor` に委譲し、対応する Application Service を実行する。

```text
InventoryReservationResultListener
  -> InventoryReservationResultHandler
  -> OptimisticLockRetryExecutor
  -> HandleInventoryReservationResultService
```

```text
PaymentConfirmationResultListener
  -> PaymentConfirmationResultHandler
  -> OptimisticLockRetryExecutor
  -> HandlePaymentConfirmationResultService
```

Result Handler は業務状態遷移を判断しない。
業務状態遷移は Application Service と `Order` 集約に委譲する。

### 5.5 OptimisticLockRetryExecutor

`OptimisticLockRetryExecutor` は、同一 `Order` に対する並行更新競合を扱うための application component である。

同じ `Order` に対する複数の result message が近いタイミングで処理される場合、複数の transaction が同じ `Order` を取得し、更新しようとする可能性がある。

この場合、`orders.version` による楽観ロックで後勝ち更新を防ぐ。

`OptimisticLockRetryExecutor` は、楽観ロック競合が発生した場合に、最大試行回数の範囲で Application Service を再実行する。

最大試行回数は application property で設定する。
未指定時の default は `3` とする。

例:

```text
ordering.optimistic-lock-retry.max-attempts = 3
```

処理イメージは以下である。

```text
OptimisticLockRetryExecutor
  -> Application Service を実行
  -> OptimisticLockingFailureException が発生した場合は再試行
  -> 最大試行回数を超えた場合は OptimisticLockRetryExceededException を送出
```

`OptimisticLockRetryExecutor` 自体は transaction を持たない。

Application Service は1回分の処理を1 transaction として実行する。
そのため、retry ごとに新しい transaction で最新の `Order` を取得し直す。

楽観ロック競合そのものは、業務的な矛盾ではない。
業務的な矛盾かどうかは、retry 後に最新の `Order` 状態を取得し、その result message を受け入れられるかどうかで判断する。

retry 後に、最新の `Order` 状態が result message を受け入れられない場合は、`CONFLICTING_MESSAGE` として Inspection View に記録する。

最大試行回数を超えても楽観ロック競合が解消しない場合、`OptimisticLockRetryExecutor` は `OptimisticLockRetryExceededException` を送出する。

この例外は Application Service では catch しない。

初期実装では、楽観ロック最大 retry 超過に対する業務的な後始末は行わない。

そのため、楽観ロック最大 retry 超過時には以下を行わない。

- `Order` の更新
- OutboxMessage の保存
- `ProcessedMessage` の保存
- Inspection View への記録
- `CONFLICTING_MESSAGE` としての記録

対象 transaction は rollback されるため、`Order`、OutboxMessage、ProcessedMessage、Inspection View は更新されない。

また、処理が完了していないため、`ProcessedMessage` は保存しない。

初期実装では、楽観ロック最大 retry 超過専用の issue type は定義しない。

同じ message が即時再配送ループに入ることを避けるため、RabbitMQ listener container では listener 例外時に requeue しない設定とする。

初期実装では、dead-letter exchange / dead-letter queue は設定しない。

そのため、楽観ロック最大 retry 超過により reject された message は、初期実装では破棄される。

結果として `Order` が中間状態に留まり続けた場合は、`StuckOrderDetector` が `STUCK_ORDER` として検出する。

## 6. Repository と Port

### 6.1 OrderRepository

`OrderRepository` は `Order` 集約の保存と取得を担う。

```java
public interface OrderRepository {
    Optional<Order> findById(OrderId orderId);
    List<Order> findStuckOrderCandidates(
        Collection<OrderStatus> statuses,
        Instant cutoff,
        int limit
    );
    void save(Order order);
}
```

`OrderRepository` は ID 採番を行わない。

ID 採番は `OrderIdGenerator` の責務とする。

永続化実装では、同一 `Order` への並行更新を検出するため、`orders.version` による楽観ロックを利用する。

楽観ロックの詳細なカラム定義は `docs/database-design.md` に記載する。

### 6.2 OrderIdGenerator

`OrderIdGenerator` は注文IDを生成する。

```java
public interface OrderIdGenerator {
    OrderId generate();
}
```

`Order` 集約は `OrderId` の生成方法を知らない。

初期実装では UUID または ULID を利用する。

将来的に Snowflake 方式や外部ID発行サービスへ差し替え可能にする。

### 6.3 OutboxMessageIdGenerator

`OutboxMessageIdGenerator` は OutboxMessage ID を生成する。

```java
public interface OutboxMessageIdGenerator {
    String generate();
}
```

`OutboxMessageMapper` は、配送対象 DomainEvent を OutboxMessage に変換するときに `OutboxMessageIdGenerator` で message ID を生成する。

OutboxMessage は ID の生成方法を知らない。

初期実装では UUID を利用する。

### 6.4 OrderInspectionIdGenerator

`OrderInspectionIdGenerator` は Inspection View ID を生成する。

```java
public interface OrderInspectionIdGenerator {
    String generate();
}
```

`OrderInspectionView` は ID の生成方法を知らない。

初期実装では UUID を利用する。

### 6.5 OutboxProcessingTokenGenerator

`OutboxProcessingTokenGenerator` は、OutboxMessage の処理試行を識別する token を生成する。

```java
public interface OutboxProcessingTokenGenerator {
    String generate();
}
```

OutboxMessage は token の生成方法を知らない。

初期実装では UUID を利用する。

### 6.6 OutboxMessageRepository

`OutboxMessageRepository` は、OutboxMessage の取得および永続化を担う Application Port である。

```java
public interface OutboxMessageRepository {
    void saveAll(List<OutboxMessage> messages);
    List<OutboxMessage> findPendingMessages(int limit);
    List<OutboxMessage> findStaleProcessingMessages(Instant threshold, int limit);
    void save(OutboxMessage message);
    boolean saveIfProcessingTokenMatches(
        OutboxMessage message,
        String expectedProcessingToken
    );
}
```

OutboxMessage は、配送対象 DomainEvent を RabbitMQ に publish するための永続化モデルである。
`saveIfProcessingTokenMatches(...)` は、publish 結果を保存しようとしている処理が、現在 DB 上で `PROCESSING` として管理されている処理と同じであることを `processingToken` で確認するために使う。

### 6.7 ProcessedMessageRepository

`ProcessedMessageRepository` は、受信済みメッセージの処理済み記録を管理する。

```java
public interface ProcessedMessageRepository {
    boolean exists(String messageId, String consumerName);
    void save(ProcessedMessage processedMessage);
}
```

同一の `(messageId, consumerName)` が存在する場合、そのメッセージは重複配送として扱う。

`ProcessedMessage` は status を持つ処理キューではない。
`processed_messages` にレコードが存在すること自体が、その consumer による処理済みを意味する。

### 6.8 OrderInspectionRepository

`OrderInspectionRepository` は、運用者向け Inspection View の保存、重複確認、解決可能な STUCK_ORDER の検索を担う。

```java
public interface OrderInspectionRepository {
    void save(OrderInspectionView inspectionView);

    boolean existsUnresolvedIssue(OrderInspectionView inspectionView);

    List<OrderInspectionView> findResolvableStuckOrders(int limit);
}
```

`issueKey` は、同じ問題を重複して記録しないための識別情報である。

例:

```text
OUTBOX_PUBLISH_FAILED
  -> outboxMessageId

CONFLICTING_MESSAGE
  -> messageId + consumerName

INVALID_MESSAGE
  -> messageId + consumerName

STUCK_ORDER
  -> orderId + status
```

`OrderInspectionRepository` は `Order` 集約の Repository ではない。
これは Query Model / Inspection View を保存するための Repository である。
`findResolvableStuckOrders` は、現在の `orders.status` が検出時の `order_status` と異なる未解決 STUCK_ORDER を、`detected_at` の古い順に最大 `limit` 件取得する。
永続化実装では PostgreSQL の native query と `FOR UPDATE SKIP LOCKED` を使い、取得した `order_inspection_views` 行のロックを解決トランザクションの終了まで保持する。
他 transaction がロック中の行は待機せずスキップし、取得件数には含めない。

### 6.9 Stuck order candidate search

`OrderRepository` は、`StuckOrderDetector` が滞留候補を batch 取得するための最小限の検索 port を持つ。

```java
List<Order> findStuckOrderCandidates(
    Collection<OrderStatus> statuses,
    Instant cutoff,
    int limit
);
```

Application 層の port には JPA 固有型を露出させない。
永続化実装では、対象 status、`status_changed_at < cutoff`、同じ注文・現在 status に対する未解決 `STUCK_ORDER` の不存在によって候補を検索し、`status_changed_at` の古い順に最大 `limit` 件を返す。
PostgreSQL の native query で `LIMIT :limit FOR UPDATE SKIP LOCKED` を適用し、取得した `orders` 行のロックを Inspection View 保存後の検出トランザクション終了まで保持する。
他 transaction がロック中の行は待機せずスキップし、取得件数には含めない。

Application 層の port と Infrastructure 層の Spring Data repository は、取得上限を `int limit` として受け取る。

対象となる status は Application 層で管理し、検索 port に渡す。

```text
AWAITING_INVENTORY_RESERVATION
AWAITING_PAYMENT_CONFIRMATION
```

## 7. Outbox pattern

本プロジェクトでは、DomainEvent を直接 RabbitMQ に publish しない。

Application Service は、Order の状態更新と OutboxMessage の保存を同一トランザクションで行う。

これにより、以下の不整合を避ける。

```text
Order は更新されたが、対応するイベントが publish されない
```

または、

```text
イベントは publish されたが、Order 更新が rollback された
```

OutboxMessage は PostgreSQL に保存する。

```text
orders
order_lines
outbox_messages
```

OutboxMessage の主な属性は以下である。

```text
id
eventType
aggregateType
aggregateId
payload
exchange
routingKey
status
occurredAt
processingStartedAt
processingToken
publishedAt
createdAt
publishFailureCount
lastError
```

初期状態は `PENDING` とする。

処理開始時に `PROCESSING` に更新し、`processingStartedAt` と `processingToken` を設定する。
`processingToken` は、処理開始ごとに発行する token であり、publish 結果を保存する際の fencing に利用する。

RabbitMQ に publish 成功後、`PUBLISHED` に更新し、`processingStartedAt` と `processingToken` を `null` に戻す。
この状態更新は、処理開始時に取得した `processingToken` と DB 上の `processingToken` が一致する場合だけ成功する。

publish 失敗時は publish 失敗として記録する。
再試行可能な publish 失敗では `PENDING` に戻し、`processingStartedAt` と `processingToken` を `null` に戻して、次回以降の scheduled 実行で再試行できるようにする。

publishFailureCount が上限に達した場合、`FAILED` に更新し、`processingStartedAt` と `processingToken` を `null` に戻した上で Inspection View に `OUTBOX_PUBLISH_FAILED` として記録する。

### 7.1 OutboxMessage に変換する DomainEvent

DomainEvent のすべてを OutboxMessage に変換するわけではない。

OutboxMessage に変換するのは、外部 module / simulator へ配送する必要がある DomainEvent のみである。

初期実装で OutboxMessage に変換する DomainEvent は以下である。

```text
InventoryReservationRequired
PaymentConfirmationRequired
OrderConfirmed
OrderCancelled
```

初期実装で OutboxMessage に変換しない DomainEvent は以下である。

```text
OrderReceived
ItemsReserved
```

`OrderReceived` は注文を受け付けた事実である。
ただし、注文作成ユースケース内で `InventoryReservationRequired` まで進むため、初期実装では外部配送しない。

`ItemsReserved` は商品確保成功を Ordering Context 内で反映した事実である。
ただし、外部 module / simulator へさらに配送する必要はない。
次に外部配送すべきイベントは `PaymentConfirmationRequired` である。

## 8. OutboxPublisher

`OutboxPublisher` は、OutboxMessage の復旧、処理開始、配送処理を順に起動する orchestration component である。
RabbitMQ への実際の publish は、`OutboxMessagePublisher` port の infrastructure 実装が担当する。

初期実装では、Spring の `@Scheduled` による polling 型 publisher とする。
`@Scheduled` は `OutboxPublisherScheduler` に付与し、`OutboxPublisher` 自体には transaction boundary を置かない。
transaction boundary は、意味のある application operation を表す各 Processor に置く。

```text
OutboxPublisherScheduler
  -> OutboxPublisher を定期実行

OutboxPublisher
  -> stale PROCESSING の復旧を起動
  -> PENDING の処理開始を起動
  -> PROCESSING の OutboxMessage を1件ずつ publish に渡す

StaleOutboxMessageRecoveryProcessor
  -> stale PROCESSING の OutboxMessage を取得
  -> processingStartedAt と processingToken を null に戻す
  -> PENDING に戻す
  -> 保存する

OutboxMessageProcessingStartProcessor
  -> 処理開始可能な PENDING の OutboxMessage を取得
  -> processingToken を発行する
  -> PROCESSING に更新する
  -> 保存する

OutboxMessagePublishProcessor
  -> RabbitMQ に publish
  -> 成功したら processingToken が一致する場合だけ PUBLISHED に更新
  -> 再試行可能な失敗なら processingToken が一致する場合だけ publishFailureCount / lastError を更新して PENDING に戻す
  -> publishFailureCount が上限に達したら processingToken が一致する場合だけ FAILED に更新
  -> FAILED の保存に成功した場合だけ OUTBOX_PUBLISH_FAILED として Inspection View に記録
```

Application Service は RabbitMQ に直接 publish しない。

OutboxPublisher は Application Service の外側にある配送担当である。

publish に失敗した OutboxMessage は、上限に達するまで次回以降の scheduled 実行で再試行する。

`PROCESSING` のまま一定時間を超えた OutboxMessage は stale とみなし、次回以降の OutboxPublisher 実行で `PENDING` に戻す。
この復旧は、RabbitMQ publish 成功後に `PUBLISHED` 保存前の process crash が発生した場合にも再配送を可能にする。
そのため、配送保証は at-least-once であり、重複配送は consumer 側の冪等性で扱う。

`processingToken` は stale recovery と publish result update の競合を fencing する。
publish 中の message が timeout を超えて stale recovery により `PENDING` に戻り、別の処理試行として再び `PROCESSING` になった場合、古い publisher が後から `PUBLISHED` や `FAILED` を保存して新しい処理試行の状態を上書きしてはならない。
そのため、OutboxMessagePublishProcessor は処理開始時点の `processingToken` を保持し、`OutboxMessageRepository.saveIfProcessingTokenMatches(...)` により、DB 上の token が一致する場合だけ状態を保存する。
token が一致しない場合、その publish 処理の保存結果は採用せず、現在の DB 状態を優先する。

再試行上限に達した OutboxMessage は `FAILED` として記録し、Query Model / Inspection View では運用者確認対象として表示する。

`OutboxPublisher` は `Order` 集約の状態を変更しない。

本プロジェクトでは、Outbox pattern の基本的な目的である「Order 更新とメッセージ配送予定の永続化を同一トランザクションで行うこと」に加えて、配送失敗を運用者確認対象として記録することを示す。

Infrastructure 層では、処理開始対象や復旧対象の選択を PostgreSQL の `FOR UPDATE SKIP LOCKED` で実現する。
ただし Application 層の port と processor は、その排他制御方式を知らない。
RabbitMQ publish 中には、処理開始対象選択時の row lock を保持しない。

## 9. RabbitMQ 連携

RabbitMQ は、境界間の非同期メッセージ配送に利用する message broker である。

RabbitMQ では、producer が message を exchange に publish する。
exchange は routing key と binding に基づいて、message を queue に配送する。
consumer は queue を購読し、RabbitMQ は購読中の consumer に message を deliver する。

consumer が処理に成功して ack を返すと、RabbitMQ は message を処理済みとして削除する。
consumer が処理中に停止した場合や ack を返せなかった場合、RabbitMQ は ack されていない message を再配送する可能性がある。

RabbitMQ は message の配送を担うが、業務処理や永続化処理は行わない。

RabbitMQ は以下を行わない。

- OutboxMessage を自動的に読み取らない
- ProcessedMessage を自動的に保存しない
- Order の状態遷移を判断しない
- 業務ルールを判断しない
- Inspection View を更新しない

Outbox と RabbitMQ の間は `OutboxPublisher` が接続する。

RabbitMQ と Ordering Context の application layer の間は `RabbitMQ Listener` と result handler が接続する。
RabbitMQ Listener は consumer として queue を購読し、受信した message を command / DTO に変換して result handler を呼び出す。

外部 result message の場合、result handler は `OptimisticLockRetryExecutor` 経由で Application Service を実行する。

RabbitMQ は、Ordering Context から外部 simulator への message 配送と、外部 simulator から Ordering Context への result message 配送の両方に利用する。

Ordering Context から外部 simulator への配送:

```text
OutboxMessage
  -> OutboxPublisher
  -> RabbitMQ Exchange
  -> RabbitMQ Queue
  -> Simulator Listener
  -> Simulator module
```

外部 simulator から Ordering Context への結果通知:

```text
Simulator module
  -> RabbitMQ Exchange
  -> RabbitMQ Queue
  -> Ordering RabbitMQ Listener
  -> Result Handler
  -> OptimisticLockRetryExecutor
  -> Ordering Application Service
```

初期実装では、publisher ごとに topic exchange を分ける。

Ordering Context が publish する外部配送対象イベントは、Ordering Context が所有する次の exchange に publish する。

```text
ordering.events
```

Ordering Context が `ordering.events` に publish する代表的な routing key は以下である。

```text
inventory.reservation.required
payment.confirmation.required
order.confirmed
order.cancelled
```

Inventory Simulator が商品確保結果を publish する場合は、Inventory 側が所有する次の exchange を使用する。

```text
inventory.events
```

代表的な routing key は以下である。

```text
inventory.reservation.succeeded
inventory.reservation.failed
```

Payment Simulator が支払い確認結果を publish する場合は、Payment 側が所有する次の exchange を使用する。

```text
payment.events
```

代表的な routing key は以下である。

```text
payment.confirmation.succeeded
payment.confirmation.failed
```

RabbitMQ topology の ownership は以下とする。

```text
Exchange
  -> Publisher が所有し、宣言する

Queue
  -> Consumer が所有し、宣言する

Binding
  -> Consumer が所有し、宣言する
```

Ordering Context は publisher として、durable な `ordering.events` を宣言する。

Inventory Simulator は consumer として、durable な `inventory.inventory-reservation-required.queue` を宣言し、`ordering.events` の `inventory.reservation.required` に binding する。
`ordering.events` は Ordering Context が所有するため、Inventory Simulator は exchange 名を参照するだけで宣言しない。

Inventory Simulator は publisher として、durable な `inventory.events` を宣言する。

Notification Simulator は consumer として、durable な `notification.order-events.queue` を宣言する。
この queue は `ordering.events` の `order.confirmed` と `order.cancelled` に binding する。
`ordering.events` は Ordering Context が所有するため、Notification Simulator は exchange 名を参照するだけで宣言しない。
Notification Simulator は今回 publisher ではないため、Notification 所有の exchange や result message は持たない。

Ordering Context は consumer として、次の durable queue と binding を宣言する。

- `ordering.inventory-reservation-results.queue` を `inventory.events` の `inventory.reservation.succeeded` / `inventory.reservation.failed` に binding する
- `ordering.payment-confirmation-results.queue` を `payment.events` の `payment.confirmation.succeeded` / `payment.confirmation.failed` に binding する

`inventory.events` は Inventory 側の publisher が所有し、`payment.events` は Payment 側の publisher が所有する。
そのため、Ordering Context はこれらの exchange 名を consumer 側 topology として参照するが、exchange 自体は宣言しない。

Topology の定義値は各 module の境界内に持つ。
同じ exchange 名や routing key が publisher 側と consumer 側の双方に必要な場合でも、別 module の Java 定義クラスを共有しない。

例えば `inventory.reservation.succeeded` は、Inventory 側では publish contract として定義し、Ordering 側では consume contract として独立して定義する。

## 10. RabbitMQ Listener

RabbitMQ Listener は、queue から message を受信し、対応する handler または Application Service を呼び出す。

外部 result message の場合、Listener は Application Service を直接呼び出さず、result handler を呼び出す。

Listener の責務は薄く保つ。

Listener が行うことは以下である。

- RabbitMQ message を受信する
- message payload を application service 用の command / message object に変換する
- 外部 result message の場合は result handler を呼び出す
- その他の単純な simulator message の場合は、対応する simulator component を呼び出す

Listener が行わないことは以下である。

- `Order` 集約を直接操作しない
- トランザクション境界を複雑に持たない
- 冪等性判定を自分で完結しない
- 業務状態遷移を判断しない
- Inspection View の issue 判定を自分で完結しない
- 楽観ロック競合の retry loop を持たない

例:

```text
InventoryReservationResultListener
  -> InventoryReservationResultHandler
  -> OptimisticLockRetryExecutor
  -> HandleInventoryReservationResultService

PaymentConfirmationResultListener
  -> PaymentConfirmationResultHandler
  -> OptimisticLockRetryExecutor
  -> HandlePaymentConfirmationResultService
```

Ordering Context が受信する外部 result message について、message payload の形式不正など、Application Service に渡す前に検出できる invalid message は、専用の変換処理またはエラーハンドリングで `INVALID_MESSAGE` として Inspection View に記録する。

ただし、Listener が業務判断を持つのではなく、invalid message として記録するための情報に変換するだけに留める。

Inventory reservation result message では、RabbitMQ の routing key により結果種別を判定する。

```text
inventory.reservation.succeeded
inventory.reservation.failed
```

payload の基本項目は以下である。

```json
{
  "messageId": "inventory-result-001",
  "orderId": "order-001",
  "occurredAt": "2026-01-01T10:00:00Z"
}
```

`InventoryReservationFailed` では、Ordering Context は商品確保失敗の詳細理由を利用しない。
商品確保失敗という事実を `INVENTORY_SHORTAGE` として注文取消に反映するため、result payload に `failureReason` が含まれていても application command には持ち込まない。
そのため、`failureReason` が欠落または blank であっても `INVALID_MESSAGE` とはしない。

`messageId` を取得できる invalid message は `INVALID_MESSAGE` として記録し、同じ message の再処理を避けるため `ProcessedMessage` も保存する。
`messageId` 自体を取得できない message は、永続的な issue key を構成できないため、初期実装では記録せず破棄する。

Payment confirmation result message でも、RabbitMQ の routing key により結果種別を判定する。

```text
payment.confirmation.succeeded
payment.confirmation.failed
```

payload の基本項目は以下である。

```json
{
  "messageId": "payment-result-001",
  "orderId": "order-001",
  "occurredAt": "2026-01-01T10:00:00Z"
}
```

`PaymentConfirmationFailed` では、Ordering Context は支払い失敗の詳細理由を利用しない。
支払い確認失敗という事実を `PAYMENT_FAILED` として注文取消に反映するため、result payload に `failureReason` が含まれていても application command には持ち込まない。
そのため、`failureReason` が欠落または blank であっても `INVALID_MESSAGE` とはしない。

`messageId` を取得できる invalid message は `INVALID_MESSAGE` として記録し、同じ message の再処理を避けるため `ProcessedMessage` も保存する。
`messageId` 自体を取得できない message は、永続的な issue key を構成できないため、初期実装では記録せず破棄する。

## 11. Inbox pattern / ProcessedMessage

本プロジェクトでは、受信側の冪等性を確保するために、Inbox pattern の考え方に基づく処理済み記録を利用する。

ただし、初期実装では受信メッセージ全体を永続キューとして管理しない。

受信メッセージの処理済み記録として `processed_messages` を保存する。

`ProcessedMessage` は以下を持つ。

```text
messageId
consumerName
messageType
aggregateId
processedAt
```

`aggregateId` は対象集約IDを表す。
対象注文を特定できない invalid message では `null` とする。

同一の `(messageId, consumerName)` がすでに存在する場合、その message は重複配送として扱う。

この場合、Application Service は Order を再変更しない。

```text
if processed_messages contains (messageId, consumerName):
    skip
else:
    process message
    save processed_message
```

`ProcessedMessage` は `Order` 集約の一部ではない。

これは注文の業務状態ではなく、メッセージ処理の技術的記録である。

`ProcessedMessage` は status を持たない。
`processed_messages` にレコードが存在すること自体が「その consumer により処理済みである」ことを意味する。

楽観ロック競合などにより transaction が rollback された場合、`ProcessedMessage` は保存されない。
処理が完了していない message を処理済みとして記録しないためである。

## 12. トランザクション境界

### 12.1 注文作成

注文作成では、以下を同一トランザクションで行う。

```text
Order 保存
OutboxMessage 保存
```

処理順序は以下である。

```text
Order.create
order.requestInventoryReservation
OrderRepository.save(order)
OutboxMessageRepository.saveAll(deliverableEvents)
commit
```

RabbitMQ への publish は、このトランザクション内では行わない。

### 12.2 商品確保結果反映

商品確保結果の反映では、以下を同一トランザクションで行う。

```text
ProcessedMessage 確認
Order 更新
Order 保存
OutboxMessage 保存
ProcessedMessage 保存
```

重複メッセージの場合は、Order を変更せず処理を終了する。

状態に合わない結果の場合は、Order を変更せず、`CONFLICTING_MESSAGE` として Inspection View に記録する。

```text
ProcessedMessage 確認
Order 取得
Order が結果を受け入れられない
OrderInspectionView 保存
ProcessedMessage 保存
commit
```

### 12.3 支払い確認結果反映

支払い確認結果の反映では、以下を同一トランザクションで行う。

```text
ProcessedMessage 確認
Order 更新
Order 保存
OutboxMessage 保存
ProcessedMessage 保存
```

重複メッセージの場合は、Order を変更せず処理を終了する。

状態に合わない結果の場合は、Order を変更せず、`CONFLICTING_MESSAGE` として Inspection View に記録する。

```text
ProcessedMessage 確認
Order 取得
Order が結果を受け入れられない
OrderInspectionView 保存
ProcessedMessage 保存
commit
```

### 12.4 楽観ロック競合

同一 `Order` に対する複数の result message が並行して処理される可能性がある。

楽観ロック競合の retry は、Application Service の外側に置く `OptimisticLockRetryExecutor` で制御する。

RabbitMQ Listener は result message ごとの handler を呼び出し、handler は `OptimisticLockRetryExecutor` 経由で Application Service を実行する。

Application Service は1回分の処理を1 transaction として実行する。
そのため、retry ごとに最新の `Order` を取得し直す。

楽観ロック競合が発生した transaction は rollback される。

retry により再実行された Application Service が成功した場合は、その retry 試行の transaction で以下を保存する。

```text
Order 更新
OutboxMessage 保存
ProcessedMessage 保存
```

retry 後に、最新の `Order` 状態が受信 result message を受け入れられない場合は、業務的な矛盾として扱い、`CONFLICTING_MESSAGE` を Inspection View に記録する。

```text
OrderInspectionView 保存
ProcessedMessage 保存
commit
```

最大試行回数を超えても楽観ロック競合が解消しない場合の扱いは、`5.5 OptimisticLockRetryExecutor` に記載する。

### 12.5 Invalid message

message として処理できない場合は、`INVALID_MESSAGE` として Inspection View に記録する。

例:

- 必須項目が欠落している
- message type が未知である
- payload の形式が不正である
- 対象 orderId が存在しない
- 数量などの値が不正である

`messageId` と `consumerName` を取得できる場合は、同一 message の再処理を避けるために `ProcessedMessage` も保存する。

```text
Invalid message 受信
  -> OrderInspectionView 保存
  -> ProcessedMessage 保存
  -> commit
```

`messageId` 自体を取得できないほど payload が壊れている場合は、`processed_messages` による重複判定はできない。

この場合、Inspection View に記録するために必要な識別情報も不足するため、初期実装では永続的な issue 記録の対象外とする。

同じ message が即時再配送ループに入ることを避けるため、RabbitMQ listener container では listener 例外時に requeue しない設定とする。

初期実装では、このケース専用の dead-letter exchange / dead-letter queue は設定しない。

そのため、識別情報を取得できない invalid message は、初期実装では破棄される。

### 12.6 Outbox publish

OutboxPublisher は、注文作成や外部結果反映とは別トランザクションで動作する。

```text
TX1 StaleOutboxMessageRecoveryProcessor
  stale PROCESSING OutboxMessage 取得
  processingStartedAt / processingToken を null に戻す
  PENDING に戻す

TX2 OutboxMessageProcessingStartProcessor
  PENDING OutboxMessage 取得
  processingToken 発行
  PROCESSING に更新

TX3.. OutboxMessagePublishProcessor
  PROCESSING OutboxMessage ごとに RabbitMQ publish
  processingToken が一致する場合だけ publish 結果を保存
  成功時は PUBLISHED に更新
```

publish 失敗時は、OutboxMessage に publish 失敗を記録する。
再試行可能な場合は `PENDING` に戻し、`processingStartedAt` と `processingToken` を `null` に戻す。

publishFailureCount が上限に達した場合は、以下を行う。

```text
OutboxMessage を FAILED に更新
processingStartedAt を null に戻す
processingToken を null に戻す
OrderInspectionView を OUTBOX_PUBLISH_FAILED として保存
commit
```

### 12.7 Stuck order の検出

`StuckOrderDetector` は orchestration のみを担当し、transaction は持たない。
STUCK_ORDER の解決と新規検出は、それぞれ別 processor の別トランザクションで実行する。
各 processor は、候補検索に `FOR UPDATE SKIP LOCKED` を使用し、取得した行のロックを同じ transaction 内の保存・commit まで保持する。
解決では `order_inspection_views` 行、検出では `orders` 行をロックする。
複数 Detector が並行実行された場合は、ロック中の候補をスキップしてほかの候補を処理する。

```text
StuckOrderDetector.detect()
  -> StuckOrderResolutionProcessor.resolveResolvableStuckOrders()
     BEGIN
     解決可能な STUCK_ORDER を解決バッチで検索・行ロック
     resolved = true と resolved_at を保存
     COMMIT
  -> StuckOrderDetectionProcessor.recordNewStuckOrders()
     BEGIN
     同じ注文・現在 status の未解決 STUCK_ORDER が存在しない stuck Order を検出バッチで検索・行ロック
     OrderInspectionView を保存
     COMMIT
```

StuckOrderDetector は Order の状態を変更しない。
STUCK_ORDER は Order 状態の正本ではなく、運用者向け Inspection View である。
Order 更新処理側に STUCK_ORDER を同期的に解決する処理は持たせない。
ただし検出処理が取得した `orders` 行はロックされるため、その行に対する Order 更新は検出トランザクション終了まで待機し得る。
Detector と Order 更新が並行した結果、一時的に古い未解決 STUCK_ORDER が残ることは許容し、後続の Detector 実行で現在の Order 状態を確認して resolved へ収束させる。

## 13. 外部結果の重複・矛盾・不正

### 13.1 重複メッセージ

同一の `(messageId, consumerName)` が `processed_messages` に存在する場合、重複メッセージとして扱う。

この場合、注文状態は変更しない。
重複メッセージは、通常は Inspection View の issue として記録しない。

理由は、RabbitMQ などの message broker では再配送が発生しうるためである。
同じ message を安全に skip できることが受信側冪等性の目的であり、重複そのものは運用者確認対象ではない。

### 13.2 状態に合わない結果

`Order` 集約は、現在状態に対して許可された結果のみ反映する。

例えば、以下は許可しない。

- 取消済み注文に後から商品確保成功を反映する
- 取消済み注文に後から支払い成功を反映する
- 成立済み注文に後から支払い失敗を反映する

このような結果を受け取った場合、`Order` 集約は `DomainException` を発生させる。

Application Service は、この例外を単なるシステムエラーとして扱わず、矛盾する外部結果または状態不一致として `CONFLICTING_MESSAGE` に記録する。

このとき、Order の状態は変更しない。

### 13.3 Invalid message

`INVALID_MESSAGE` は、message として処理できない入力を表す。

例:

- 必須項目が欠落している
- message type が未知である
- payload の形式が不正である
- 対象 orderId が存在しない
- 値オブジェクトを生成できない値が含まれている

`CONFLICTING_MESSAGE` との違いは以下である。

```text
CONFLICTING_MESSAGE
  message 形式は正しい
  ただし現在の Order 状態と矛盾する

INVALID_MESSAGE
  message 形式・必須項目・参照先が不正
  そもそも業務処理として反映できない
```

### 13.4 楽観ロック競合

楽観ロック競合は、同一 `Order` に対する一時的な並行更新競合である。

これは、受信 result message が業務的に矛盾していることを意味しない。

そのため、楽観ロック競合を即座に `CONFLICTING_MESSAGE` として Inspection View に記録しない。

`CONFLICTING_MESSAGE` として扱うのは、最新の `Order` 状態を取得し直した後でも、受信 result message を業務的に受け入れられない場合である。

```text
楽観ロック競合
  -> 並行更新競合
  -> retry 対象
  -> それ自体は Inspection View の issue ではない

CONFLICTING_MESSAGE
  -> 最新の Order 状態と result message の業務的な矛盾
  -> Inspection View に記録する
```

楽観ロック競合時の retry 制御、および最大試行回数超過時の扱いは、`5.5 OptimisticLockRetryExecutor` に記載する。

### 13.5 Stuck order

`STUCK_ORDER` は、一定時間以上、中間状態に留まり、次の result message が返ってきていない注文を表す。

対象となる代表的な状態は以下である。

```text
AWAITING_INVENTORY_RESERVATION
AWAITING_PAYMENT_CONFIRMATION
```

`STUCK_ORDER` は、受信 message の矛盾や不正を表すものではない。

これは、非同期処理のどこかで処理が止まっている可能性を表す運用上の検出結果である。

`STUCK_ORDER` は Order 集約の状態を変更しない。
運用者確認対象として Inspection View に記録する。

具体的な検出条件、threshold、処理フローは `16. StuckOrderDetector` に記載する。

## 14. 後続処理への接続

`OrderConfirmed` と `OrderCancelled` は、後続処理の起点となる。

ただし、`Order` 集約は通知依頼や在庫解放依頼を直接表現しない。

### 14.1 注文成立後

`OrderConfirmed` が publish された場合、Notification Simulator が購読し、顧客通知をシミュレートする。

```text
OrderConfirmed
  -> Ordering Outbox
  -> ordering.events
  -> order.confirmed
  -> notification.order-events.queue
  -> Notification Simulator
```

通知成功・通知失敗は、`Order` 集約の状態を変更しない。

Notification Simulator は `messageId`、`orderId`、`customerId` を受け取り、INFO log に顧客通知のシミュレーション結果を出力する。常に成功扱いとし、実際の email・SMS・外部 notification provider には接続しない。
database persistence、Inbox、Outbox、duplicate elimination は持たないため、RabbitMQ の at-least-once delivery により再配送された message は再度 log を出力する。
初期実装では result message、`NotificationSucceeded`、`NotificationFailed` を publish しない。そのため、通知失敗を `FOLLOW_UP_PROCESS_FAILED` として記録する処理は実装しない。

### 14.2 注文取消後

`OrderCancelled` が publish された場合、Notification Simulator が購読し、顧客通知をシミュレートする。

```text
OrderCancelled
  -> Ordering Outbox
  -> ordering.events
  -> order.cancelled
  -> notification.order-events.queue
  -> Notification Simulator
```

Inventory Simulator は在庫予約状態を永続化しないため、初期実装では `OrderCancelled` を購読せず、在庫解放処理も実装しない。

Notification Simulator は取消通知も INFO log でシミュレートし、常に成功扱いとする。`NotificationFailed` と `FOLLOW_UP_PROCESS_FAILED` の連携は将来拡張とする。

### 14.3 FOLLOW_UP_PROCESS_FAILED の扱い

`FOLLOW_UP_PROCESS_FAILED` は、注文成立後または注文取消後に起動される後続処理が失敗したことを表す。

例:

- `OrderConfirmed` を受信した後の顧客通知失敗
- `OrderCancelled` を受信した後の顧客通知失敗
- 将来、Inventory module に在庫予約状態と在庫解放処理を導入した場合の、確保済み商品解放失敗

これらの失敗は、Ordering Context が直接判定するものではない。

Notification module や Inventory module など、後続処理を担当する module / BC が失敗を検知し、失敗イベントを publish することで Inspection View に反映する。

例:

```text
OrderConfirmed
  -> Notification module
  -> notification failed
  -> NotificationFailed
  -> Inspection handler
  -> FOLLOW_UP_PROCESS_FAILED
```

将来、Inventory module に在庫予約状態と在庫解放処理を導入する場合は、以下のような拡張が可能である。

```text
OrderCancelled(reason = PAYMENT_FAILED)
  -> Inventory module
  -> reserved items release failed
  -> ReservedItemsReleaseFailed
  -> Inspection handler
  -> FOLLOW_UP_PROCESS_FAILED
```

初期実装の Inventory Simulator は在庫予約状態を保持せず、在庫解放処理も実装しない。
そのため、初期実装では `ReservedItemsReleaseFailed` は発生しない。

また、初期実装では `FOLLOW_UP_PROCESS_FAILED` は設計上の issue type として定義するが、後続処理失敗イベントの publish / consume は実装しない。
`FOLLOW_UP_PROCESS_FAILED` の検出は将来拡張対象とする。

重要な点として、Notification module や Inventory module が Ordering Context の `order_inspection_views` を直接更新する設計にはしない。
同一 Spring Boot アプリケーション内のモジュラモノリスであっても、境界間連携は message を介して行う。

## 15. Query Model / Inspection View

本プロジェクトでは、注文状態を変更する Command Model と、注文処理状況を参照する Query Model / Inspection View を分離する。

Command Model では、`Order` 集約が注文状態の正本を管理し、状態遷移と不変条件を守る。

Query Model / Inspection View では、OutboxMessage の配送状態、再試行上限到達、矛盾した外部結果、invalid message、stuck order、後続処理失敗などを運用者向けに参照できる形で表現する。

Query Model / Inspection View は注文状態の正本ではない。
運用者が注文処理プロセスの滞留や異常を確認するための参照モデルである。

初期実装では、Query Model / Inspection View を実装対象とする。
これは、非同期処理における失敗、滞留、矛盾を Order 集約に混ぜず、運用者向け参照モデルとして分離する設計を示すためである。

この Inspection View は、`orders` の状態を同期するための非同期 projection ではない。
Command 処理、OutboxPublisher、StuckOrderDetector などが検出した issue を、検出した処理の transaction 内で保存する。

代表的な項目は以下である。

- orderId
- orderStatus
- issueType
- issueKey
- issueReason
- eventType
- outboxMessageId
- messageId
- consumerName
- publishFailureCount
- lastError
- detectedAt
- suggestedAction
- resolved
- resolvedAt

### 15.1 issue_type

Inspection View では、運用者が確認すべき問題を `issueType` として分類する。

設計上の issue type は以下である。

```text
OUTBOX_PUBLISH_FAILED
CONFLICTING_MESSAGE
INVALID_MESSAGE
STUCK_ORDER
FOLLOW_UP_PROCESS_FAILED
```

初期実装で扱う issue type は以下である。

```text
OUTBOX_PUBLISH_FAILED
CONFLICTING_MESSAGE
INVALID_MESSAGE
STUCK_ORDER
```

`FOLLOW_UP_PROCESS_FAILED` は将来拡張対象とする。

### 15.2 issue_type ごとの更新契機

`OUTBOX_PUBLISH_FAILED` は、OutboxPublisher が OutboxMessage の publish 失敗回数上限に達したときに記録する。

```text
outbox_messages.status = FAILED
  -> order_inspection_views.issue_type = OUTBOX_PUBLISH_FAILED
```

`CONFLICTING_MESSAGE` は、外部結果 message の形式は正しいが、現在の Order 状態と矛盾している場合に記録する。

```text
Order が受け入れられない result message
  -> order_inspection_views.issue_type = CONFLICTING_MESSAGE
```

`INVALID_MESSAGE` は、message として処理できない入力を受信した場合に記録する。

```text
invalid payload / unknown message type / missing required field
  -> order_inspection_views.issue_type = INVALID_MESSAGE
```

`STUCK_ORDER` は、StuckOrderDetector が中間状態で滞留している注文を検出した場合に記録する。

```text
AWAITING_* and status_changed_at < now - threshold
  -> order_inspection_views.issue_type = STUCK_ORDER
```

`FOLLOW_UP_PROCESS_FAILED` は、後続処理側 module / BC が失敗を検知し、失敗イベントを publish した場合に記録する将来拡張対象である。

```text
NotificationFailed / ReservedItemsReleaseFailed
  -> order_inspection_views.issue_type = FOLLOW_UP_PROCESS_FAILED
```

初期実装では、後続処理失敗イベントの publish / consume は実装しないため、`FOLLOW_UP_PROCESS_FAILED` は発生しない。

### 15.3 suggested_action

`suggestedAction` は、運用者向けの確認・対応方針を表す。

例:

```text
OUTBOX_PUBLISH_FAILED
  -> RabbitMQ の状態と OutboxPublisher のログを確認する

CONFLICTING_MESSAGE
  -> 受信 message と現在の Order 状態を確認する

INVALID_MESSAGE
  -> payload、message type、必須項目、orderId を確認する

STUCK_ORDER
  -> OutboxMessage、RabbitMQ queue、result consumer の状態を確認する

FOLLOW_UP_PROCESS_FAILED
  -> 後続処理側の失敗理由を確認する
```

初期実装では、`suggestedAction` は固定文言で設定する。

## 16. StuckOrderDetector

`StuckOrderDetector` は、一定時間以上、中間状態に留まっている注文を検出する application component である。

非同期処理では、外部結果 message が常に成功または失敗として返るとは限らない。
RabbitMQ、simulator、listener、または外部処理のどこかで処理が止まり、注文が中間状態のまま残る可能性がある。

対象となる状態は以下である。

```text
AWAITING_INVENTORY_RESERVATION
AWAITING_PAYMENT_CONFIRMATION
```

検出条件は以下である。

```text
status = AWAITING_INVENTORY_RESERVATION
and status_changed_at < now - threshold
```

```text
status = AWAITING_PAYMENT_CONFIRMATION
and status_changed_at < now - threshold
```

複数 Detector の並行実行では、PostgreSQL の `FOR UPDATE SKIP LOCKED` により検出・解決それぞれの候補行を分担する。
ロック中の行は batch size に数えず、ロックされていない候補を最大 batch size 件取得する。
取得順は、検出が `status_changed_at`、解決が `detected_at` の古い順である。

Detector 全体を直列化する distributed lock、ShedLock、leader election や、Outbox のような永続的な claim status / processing token は導入しない。
行ロックは各 processor の transaction 内に閉じ、解決と検出を別 transaction で実行する。

threshold は application configuration で設定する。

例:

```text
ordering.stuck-order-detector.threshold = PT30M
ordering.stuck-order-detector.detection-batch-size = 100
ordering.stuck-order-detector.resolution-batch-size = 100
```

処理フローは以下である。

```text
StuckOrderDetector
  -> StuckOrderResolutionProcessor
     -> 解決可能な STUCK_ORDER を取得
     -> resolved = true と resolved_at を保存
  -> StuckOrderDetectionProcessor
     -> stuck order candidates を取得
     -> OrderInspectionView を作成
     -> order_inspection_views に保存
```

`StuckOrderDetector` は、`Order` 集約の状態を変更しない。
検出結果は、運用者向け Query Model / Inspection View に記録する。

同じ注文に対して同じ `STUCK_ORDER` を重複して作成しないように、未解決の Inspection View がすでに存在する場合は追加作成しない。

`STUCK_ORDER` は結果整合性で扱う。
Order 更新処理側に STUCK_ORDER 解決処理を追加して即時同期する設計にはしない。
古い未解決 STUCK_ORDER が一時的に残った場合も、後続の Detector 実行で resolved へ収束させる。

`STUCK_ORDER` を検出するため、永続化モデルでは現在の状態に遷移した時刻として `status_changed_at` を保存する。
`status_changed_at` の詳細は `docs/database-design.md` に記載する。

## 17. Simulator module

本プロジェクトでは、Inventory、Payment、Notification は独立した Bounded Context または deployable service としては実装しない。

これらは、Ordering Context の外部依存をシミュレートするための simulator module として、同一 Spring Boot アプリケーション内に配置する。

Ordering Context は simulator module の具象処理を直接呼び出さない。
境界間の連携は RabbitMQ message を通じて行う。

Inventory simulator は、`InventoryReservationRequired` を受信し、在庫確保成功または在庫確保失敗を表す result message を publish する。

在庫判定には `inventory.simulator.unavailable-product-ids` の設定値を使用する。
要求に含まれる商品のうち 1 件でも設定値に含まれる場合は `inventory.reservation.failed`、1 件も含まれない場合は `inventory.reservation.succeeded` へ publish する。

結果 message の `messageId` は、要求 message の `messageId` から次の形式で生成する。

```text
inventory-reservation-result:<requestMessageId>
```

同じ要求が再配送された場合は同じ `messageId` の結果を再度 publish する。
Inventory Simulator には database persistence、Inbox、Outbox、重複排除を持たせない。

Payment simulator は、`PaymentConfirmationRequired` を受信し、支払い確認成功または支払い確認失敗を表す result message を publish する。

支払い確認の判定には `payment.simulator.failed-customer-ids` の設定値を使用する。
要求の `customerId` が設定値に含まれる場合は `payment.confirmation.failed`、含まれない場合は `payment.confirmation.succeeded` へ publish する。

結果 message の `messageId` は、要求 message の `messageId` から次の形式で生成する。

```text
payment-confirmation-result:<requestMessageId>
```

同じ要求が再配送された場合は同じ `messageId` の結果を再度 publish する。
Payment Simulator には database persistence、Inbox、Outbox、重複排除を持たせない。

在庫確保失敗と支払い確認失敗は、Ordering Context の業務状態に影響する。
そのため、これらは初期実装で扱う。

Notification simulator は、`OrderConfirmed` または `OrderCancelled` を受信し、顧客通知処理をシミュレートする。

Inventory Simulator は在庫予約状態を永続化しないため、初期実装では `OrderCancelled` を購読せず、在庫解放処理も実装しない。

初期実装では、Notification simulator は成功扱いで処理する。
Notification simulator は、`NotificationFailed` のような後続処理失敗イベントを publish しない。

そのため、`FOLLOW_UP_PROCESS_FAILED` は issue type として定義するが、初期実装では発生しない。

これにより、単一アプリケーション構成でありながら、境界間の非同期連携、結果整合性、重複メッセージ、滞留検出を検証できる。

## 18. パッケージ構成案

初期実装では、以下のような package 構成とする。

```text
io.github._hey.order_processing_platform
  OrderProcessingPlatformApplication
  ordering
    domain
      model
      event
    application
      command
      result
      service
      port
      outbox
        payload
      inbox
      handler
      retry
      inspection
      exception
    infrastructure
      config
      id
      persistence
      messaging
        rabbitmq
      scheduling

  inventory
    application
      InventoryReservationRequest
      InventoryReservationResult
      InventoryReservationSimulator
    infrastructure
      config
      messaging

  payment
    application
      PaymentConfirmationRequest
      PaymentConfirmationResult
      PaymentConfirmationSimulator
    infrastructure
      config
      messaging

  notification
    application
      NotificationRequest
      NotificationType
      NotificationSimulator
    infrastructure
      messaging
```

`ordering`, `inventory`, `payment`, `notification` は、業務上の境界を表す module である。

`ordering` から `inventory`, `payment`, `notification` の application service を直接呼び出してはならない。

境界間連携は RabbitMQ message を介して行う。

`ordering.application.outbox` は、OutboxMessage、配送対象 DomainEvent から OutboxMessage への mapper、Outbox 配送の application component を扱う。

`ordering.application.port` は、Repository、ID generator、message broker、payload serializer など、application 層から外部実装へ依存するための port を扱う。

`ordering.application.outbox.OutboxPublisher` は、保存済み OutboxMessage の取得と配送処理の起動を担当する application component として扱う。

`ordering.application.outbox.OutboxMessageProcessingStartProcessor` は、PENDING の OutboxMessage を処理開始対象として取得し、`processingToken` を発行して PROCESSING に更新する application component として扱う。

`ordering.application.outbox.OutboxMessagePublishProcessor` は、OutboxMessage 単位の publish、publish failure count 更新、FAILED 化、Inspection View 記録判断を担当する application component として扱う。
publish 結果の保存は、処理開始時点の `processingToken` が DB 上の `processingToken` と一致する場合だけ行う。

`ordering.application.port.OutboxMessagePublisher` は、OutboxMessage を外部 message broker に publish するための port である。

`ordering.application.port.OutboxProcessingTokenGenerator` は、OutboxMessage の処理試行を識別する token を発行するための port である。

`ordering.infrastructure.messaging.rabbitmq.RabbitMqOutboxMessagePublisher` は、`OutboxMessagePublisher` port の RabbitMQ 実装である。

`ordering.infrastructure.scheduling.OutboxPublisherScheduler` は、OutboxPublisher の定期実行起動だけを担当する。

`ordering.application.inbox` は、受信 message の処理済み記録を扱う。

`ordering.application.handler` は、RabbitMQ listener から受け取った message を Ordering Context の application service に橋渡しする handler を扱う。

`ordering.application.retry` は、Ordering Context の result handling で発生する楽観ロック競合の再試行制御を扱う。

`ordering.application.inspection` は、運用者向け Query Model / Inspection View の application model を扱う package である。

`ordering.application.inspection` は `Order` 集約の状態を変更しない。
Inspection View の更新は、OutboxPublisher、外部結果処理 Application Service、StuckOrderDetector などから発生する運用上の issue を記録するために行う。

`ordering.infrastructure.scheduling.StuckOrderDetectorScheduler` は定期実行の起動だけを担当する。
滞留判定や Inspection View の更新判断は `ordering.application.inspection.StuckOrderDetector` に委譲する。
`StuckOrderDetector` は processor を順に呼び出すだけで、transaction boundary は processor 側に置く。

将来的には ArchUnit により、以下の依存方向を検査する。

```text
ordering package must not depend on inventory package
ordering package must not depend on payment package
ordering package must not depend on notification package

inventory package must not update ordering persistence directly
payment package must not update ordering persistence directly
notification package must not update ordering persistence directly
```

## 19. 初期実装順序

Application 層以降は、以下の順で実装する。

1. `application-design.md` の確定
2. `docs/openapi.yaml` の作成
3. `docs/database-design.md` の作成
4. `OrderRepository`, `OrderIdGenerator` の interface 作成
5. `OutboxMessage`, `OutboxMessageRepository`, `OutboxMessageIdGenerator`, `OutboxPayloadSerializer` の interface 作成
6. 配送対象 DomainEvent を OutboxMessage に変換する mapper の作成
7. `CreateOrderService` で Order 保存と配送対象 DomainEvent の OutboxMessage 保存を実装
8. `ProcessedMessage`, `ProcessedMessageRepository` の interface 作成
9. `HandleInventoryReservationResultService` の実装
10. `HandlePaymentConfirmationResultService` の実装
11. `OptimisticLockRetryExecutor` の実装
12. `InventoryReservationResultHandler`, `PaymentConfirmationResultHandler` の実装
13. PostgreSQL 永続化
14. `OutboxProcessingTokenGenerator`, OutboxPublisher, OutboxMessageProcessingStartProcessor, OutboxMessagePublishProcessor, StaleOutboxMessageRecoveryProcessor の実装
15. RabbitMQ publish / listener 実装
16. Inventory / Payment simulator 実装
17. Notification simulator 実装
18. 冪等性・重複メッセージのテスト
19. 楽観ロック競合時の retry テスト
20. `OrderInspectionView`, `OrderInspectionRepository` の実装
21. `OUTBOX_PUBLISH_FAILED` の Inspection View 記録
22. `CONFLICTING_MESSAGE` / `INVALID_MESSAGE` の Inspection View 記録
23. `StuckOrderDetector` の実装
24. Query Model / Inspection View の参照 API または確認手段の実装
25. README / ADR の更新

`FOLLOW_UP_PROCESS_FAILED` の検出は初期実装には含めない。
これは、後続処理側 module / BC が失敗イベントを publish し、それを Inspection View 側が consume する将来拡張として扱う。

## 20. この設計で重要な判断

本設計で重要な判断は以下である。

- Application Service は RabbitMQ に直接 publish しない
- Order 更新と OutboxMessage 保存を同一トランザクションで行う
- RabbitMQ への配送は OutboxPublisher が行う
- DomainEvent のすべてを OutboxMessage に変換せず、外部配送対象のイベントだけを変換する
- RabbitMQ Listener は薄く保つ
- 外部 result message の Listener は Application Service を直接呼ばず、result handler を呼び出す
- result handler は `OptimisticLockRetryExecutor` 経由で Application Service を実行する
- 楽観ロック競合は業務矛盾ではなく、一時的な並行更新競合として扱う
- 楽観ロック競合が最大試行回数を超えても解消しない場合は、業務的な後始末は行わない
- 楽観ロック最大 retry 超過時には、`ProcessedMessage` を保存せず、Inspection View にも記録しない
- listener 例外時に同じ message が即時再配送ループに入らないよう、RabbitMQ listener container では requeue しない設定とする
- 初期実装では dead-letter exchange / dead-letter queue は設定しない
- requeue されない message は破棄される
- 受信側では ProcessedMessage により重複処理を防ぐ
- ProcessedMessage は status を持たず、レコードの存在を処理済み記録とする
- 処理が rollback された場合、ProcessedMessage は保存しない
- Order 集約は現在状態に反する外部結果を反映しない
- 矛盾した外部結果は `CONFLICTING_MESSAGE` として Inspection View に記録する
- invalid message は `INVALID_MESSAGE` として Inspection View に記録する
- 中間状態で滞留した注文は `STUCK_ORDER` として Inspection View に記録する
- Query Model / Inspection View は初期実装の対象とする
- Inspection View は非同期 projection ではなく、検出した issue を記録する運用者向け参照モデルである
- Inspection View には `retryable` を持たせず、運用者向けの `suggestedAction` を持たせる
- 通知結果や商品解放結果は Order 集約に含めない
- `FOLLOW_UP_PROCESS_FAILED` は設計上の分類として残すが、初期実装では将来拡張対象とする
- 初期実装では Notification simulator は後続処理失敗イベントを publish しない
- Notification / Inventory などの後続処理 module が Ordering の永続化を直接更新しない
- 初期実装では、単一 Spring Boot アプリケーション内のモジュラモノリスとしつつ、境界間連携は RabbitMQ message を介して行う
