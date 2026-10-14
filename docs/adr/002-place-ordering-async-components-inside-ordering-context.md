# ADR 002: Place ordering async components inside ordering context 

## Status

Accepted

## Context

本プロジェクトでは、Ordering context において、注文作成、在庫引当結果処理、支払い確認結果処理を非同期 message と Outbox pattern によって接続する。

当初は、root-level に `messaging` package を置き、Outbox / Inbox / retry / RabbitMQ 関連 component をまとめる案があった。

```text
io.github._hey.order_processing_platform
  messaging
    outbox
      OutboxMessage
      OutboxMessageStatus
      OutboxMessageRepository
      OutboxPublisher
      OutboxMessageProcessingStartProcessor
      OutboxMessagePublishProcessor
      StaleOutboxMessageRecoveryProcessor
    inbox
      ProcessedMessage
      ProcessedMessageRepository
    retry
      OptimisticLockRetryExecutor
    rabbitmq
```

しかし、初期実装で扱う Outbox / Inbox / retry は、汎用 messaging platform ではなく、Ordering の非同期注文処理に密接に関係している。

例えば、`OutboxMessage` は Ordering の `DomainEvent` を外部配送可能な message として保存するための application component である。

`ProcessedMessage` は、Ordering が result message を処理する際に、同一 message の重複処理を防ぐために使う。

`OptimisticLockRetryExecutor` は、同一 `Order` に対する並行 result message 処理の競合を扱うための application component である。

これらを root-level `messaging` package に配置すると、全 bounded context で共有される platform-level messaging component のように見えてしまう。

現時点では、複数 bounded context で共有すべき messaging infrastructure はまだ明確ではない。

そのため、初期実装では Ordering 固有の非同期処理 component を Ordering context 内に配置する。

また、Outbox payload の JSON serialization についても、`OutboxMessageMapper` から Jackson の `ObjectMapper` を直接使う案がある。

しかし、Jackson は JSON serialization の具体技術であり、domain / application のユースケース判断ではない。

そのため、payload serialization は application port として抽象化し、Jackson を使った具体実装は infrastructure adapter として分離する。

## Decision

初期実装では、root-level `messaging` package を使用しない。

変更前に root-level `messaging` package として想定していた Outbox / Inbox / retry 関連 component は、Ordering の非同期注文処理に密接であるため、Ordering context 配下に配置する。

Outbox 関連の application component は以下に配置する。

```text
ordering.application.outbox
  OutboxMessage
  OutboxMessageStatus
  OutboxMessageMapper
  OutboxPublisher
  OutboxMessageProcessingStartProcessor
  OutboxMessagePublishProcessor
  StaleOutboxMessageRecoveryProcessor
  payload
```

Inbox 関連の application component は以下に配置する。

```text
ordering.application.inbox
  ProcessedMessage
```

retry 関連の application component は以下に配置する。

```text
ordering.application.retry
  OptimisticLockRetryExecutor
```

application から外部技術へ依存する箇所は port として定義する。

```text
ordering.application.port
  OrderRepository
  OutboxMessageRepository
  ProcessedMessageRepository
  OutboxPayloadSerializer
```

識別子生成を application port として扱う場合は、同じく `ordering.application.port` に配置する。

```text
ordering.application.port
  OrderIdGenerator
  OutboxMessageIdGenerator
  OutboxProcessingTokenGenerator
  OrderInspectionIdGenerator
```

Outbox payload DTO は以下に配置する。

```text
ordering.application.outbox.payload
  OutboxPayload
  OrderLinePayload
  InventoryReservationRequiredPayload
  PaymentConfirmationRequiredPayload
  OrderConfirmedPayload
  OrderCancelledPayload
```

Outbox payload の serialization は application port として定義する。

```java
public interface OutboxPayloadSerializer {

    String serialize(OutboxPayload payload);
}
```

Jackson を使った具体実装は infrastructure adapter として配置する。

```text
ordering.infrastructure.messaging
  JacksonOutboxPayloadSerializer
```

`OutboxMessageMapper` は Jackson、`ObjectMapper`、RabbitMQ に直接依存しない。

`OutboxMessageMapper` は payload DTO を作成し、payload の文字列化を `OutboxPayloadSerializer` に委譲する。

UUID を使った識別子生成の具体実装は、永続化 adapter ではないため、persistence ではなく infrastructure の id 用 package に配置する。

```text
ordering.infrastructure.id
  UuidOrderIdGenerator
  UuidOutboxMessageIdGenerator
  UuidOrderInspectionIdGenerator
  UuidOutboxProcessingTokenGenerator
```

RabbitMQ publisher / listener adapter は、後続の実装段階で `ordering.infrastructure.messaging.rabbitmq` 配下に配置する。

persistence adapter は、後続の実装段階で `ordering.infrastructure.persistence` 配下に配置する。

Spring DI annotation は、Spring container による wiring が必要になった段階で追加する。

## Consequences

Ordering の application 層に、Outbox / Inbox / retry の責務が明示される。

root-level `messaging` package を作らないことで、初期実装時点の Outbox / Inbox / retry が Ordering の非同期注文処理に属することを明確にできる。

`OutboxMessageMapper` は、Ordering の `DomainEvent` を `OutboxMessage` に変換する責務に集中できる。

`OutboxPayloadSerializer` を port にしたことで、application 層は Jackson に直接依存しない。

`JacksonOutboxPayloadSerializer` を infrastructure adapter に置くことで、payload serialization の具体技術を infrastructure 層に閉じ込められる。

`OrderIdGenerator`、`OutboxMessageIdGenerator`、`OrderInspectionIdGenerator` を port として扱うことで、unit test では固定IDを返す ID generator を使い、本番用 adapter では UUID を使える。

UUID を使った ID generator を `infrastructure.id` に置くことで、永続化 adapter と識別子生成 adapter を混ぜずに扱える。

将来、複数 bounded context で共有すべき messaging infrastructure が明確になった場合は、その時点で root-level package への切り出しを検討する。

一方で、root-level `messaging` package にまとめる場合と比べて、Ordering 配下の package はやや大きくなる。

## Alternatives Considered

### root-level messaging package に Outbox / Inbox / retry を置く

以下のような構成を検討した。

```text
io.github._hey.order_processing_platform
  messaging
    outbox
    inbox
    retry
    rabbitmq
```

この構成は、複数 bounded context で共有する messaging infrastructure が存在する場合には有効である。

しかし、現時点の Outbox / Inbox / retry は Ordering の注文処理に密接であり、共有基盤として抽出するには早い。

そのため、初期実装では採用しない。

### OutboxMessageMapper から ObjectMapper を直接使う

`OutboxMessageMapper` 内で Jackson の `ObjectMapper` を直接使う案も検討した。

この案は実装が単純になる一方で、application 層が Jackson に直接依存する。

本プロジェクトでは、payload serialization を infrastructure の関心事として扱うため、この案は採用しない。

## Notes

この ADR は、初期実装における Ordering の非同期処理 component の配置方針を記録する。

RabbitMQ publisher / listener、JPA persistence adapter、Spring DI wiring、transaction boundary、inspection 関連 package は後続の実装段階で扱う。