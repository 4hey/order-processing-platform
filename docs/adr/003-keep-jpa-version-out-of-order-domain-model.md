# ADR 003: Keep JPA version out of order domain model

## Status

Accepted

## Context

Ordering context では、後続の inventory / payment result handler において、既存の `Order` を取得し、状態遷移させ、再保存する必要がある。

同一 `Order` に対する並行更新を検出するため、`orders.version` は JPA の `@Version` として使用する。

一方で、`version` は JPA / Hibernate が optimistic locking のために使用する persistence の関心事であり、Ordering domain における業務概念ではない。

そのため、`OrderEntity -> Order -> OrderEntity` の変換において、JPA version を `Order` Domain Model に露出させるかどうかを決める必要がある。

## Decision

`Order` Domain Model には JPA version を持たせない。

`Order` は、注文ID、顧客ID、注文明細、注文状態、取消理由、作成日時、状態変更日時、成立日時、取消日時、DomainEvent のみを扱う。

JPA version は `OrderEntity` の `@Version` field としてのみ扱う。

既存 `Order` を更新する場合、`JpaOrderRepository.save(Order order)` では、新しい `OrderEntity` を作り直して保存しない。

代わりに、Repository adapter が既存の managed `OrderEntity` を取得し、Domain Model の現在状態を `updateFrom(order)` によって反映する。

これにより、JPA が保持している version を維持したまま update でき、flush / commit 時に optimistic locking が機能する。

Repository adapter 自体には use case 単位の transaction boundary を置かない。

注文作成や result handling では、Application Service / Result Handler 側に transaction boundary を置き、`Order` の保存、`OutboxMessage` の保存、必要に応じた `ProcessedMessage` の保存を同一 transaction 内で実行する。

## Consequences

`Order` Domain Model は JPA / Hibernate に依存しない。

`Order` は `@Entity`、`@Version`、JPA managed state、dirty checking を知らない。

JPA version は `ordering.infrastructure.persistence` 内に閉じる。

既存 `Order` の更新時には、`JpaOrderRepository` が既存 `OrderEntity` を取得し、managed entity を更新する必要がある。

そのため、既存更新において単純に `OrderEntity.from(order)` で新しい Entity を作り直して `save` する実装は禁止する。

Application Service / Result Handler は transaction boundary を明示する必要がある。

Repository adapter を単独で直接呼び出す場合、呼び出し側が transaction を管理する必要がある。

## Alternatives considered

### JPA version を Order Domain Model に持たせる

`Order` に `version` を持たせ、`OrderEntity -> Order -> OrderEntity` の変換時に version を往復させる案。

この案では、読み取り時点の version を Domain Model 経由で保持できる。

しかし、version は業務概念ではなく JPA / Hibernate の optimistic locking に関する persistence の関心事である。

そのため、Domain Model が永続化技術の都合を知ることになる。

この案は採用しない。

### Repository method 単位で transaction boundary を置く

`JpaOrderRepository.findById(...)` や `JpaOrderRepository.save(...)` に `@Transactional` を付ける案。

Repository 単体では扱いやすくなる。

しかし、注文作成や result handling では、複数 repository 操作を同一 transaction に含める必要がある。

Repository method 単位で transaction boundary を置くと、use case 全体の transaction boundary が曖昧になる。

この案は採用しない。