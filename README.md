# Order Processing Platform

ECサイトの注文処理を題材に、**非同期メッセージングにおける整合性、冪等性、並行性制御、障害検出**を実装したバックエンドポートフォリオです。

Java / Spring Bootを使用し、Domain-Driven Design（DDD）の考え方を取り入れて、注文受付から在庫確保、支払い確認、注文成立・取消までの処理を構築しています。

## 1. Overview

本プロジェクトでは、ECサイトにおける注文処理を対象として、複数の業務コンテキストが非同期に連携するシステムを実装しています。

注文処理では、注文データの保存だけでなく、在庫確保や支払い確認など、異なる業務領域との連携が必要になります。非同期連携を採用した場合、メッセージの重複配送、処理途中の障害、並行更新による競合、処理の停滞などを考慮する必要があります。

本プロジェクトでは、これらの課題に対して、以下の設計・実装を行っています。

- **Transactional Outbox Pattern**：注文状態の更新と配送対象メッセージの永続化を同一DBトランザクションで実行
- **Inbox Pattern**：処理済みメッセージを記録し、重複配送による注文状態の二重更新を防止
- **Optimistic Locking**：同一注文に対する並行更新の競合を検出し、リトライによって処理
- **Multi-instance Coordination**：行ロックとProcessing Tokenを使用して、複数インスタンスによるバックグラウンド処理を制御
- **Inspection View**：メッセージ処理の異常や停滞を記録し、運用者による調査を支援
- **Query API**：顧客・運用者向けの参照処理を提供し、一覧取得にはKeyset Paginationを採用

実装はOrdering Contextを中心としたモジュラモノリスとし、Inventory、Payment、Notificationの各コンテキストはSimulatorとして簡略化しています。

これにより、外部サービスの本格的な業務処理を実装することなく、コンテキスト境界、非同期連携、および障害時の振る舞いを検証できる構成としています。

## 2. Order Processing Flow

注文受付から注文成立・取消までの処理は、以下の流れで進行します。

```mermaid
flowchart TD
    A["POST /orders<br/>AWAITING_INVENTORY_RESERVATION"]
    B{"Inventory Reservation"}
    C["AWAITING_PAYMENT_CONFIRMATION"]
    D{"Payment Confirmation"}
    E["CONFIRMED"]
    F["CANCELLED<br/>INVENTORY_SHORTAGE"]
    G["CANCELLED<br/>PAYMENT_FAILED"]
    H["Customer Notification"]

    A --> B
    B -->|Success| C
    B -->|Failure| F
    C --> D
    D -->|Success| E
    D -->|Failure| G
    E --> H
    F --> H
    G --> H
```

1. 顧客からの注文を受け付け、注文情報を保存するとともに、Inventory Reservation（商品確保）を要求します。
2. Inventory Reservationで商品確保の成否を判定し、その結果を返します。
3. 商品確保に成功した場合はPayment Confirmation（支払い確認）を要求し、失敗した場合は注文を取り消します。
4. Payment Confirmationで支払い確認の成否を判定し、その結果を返します。
5. 支払い確認に成功した場合は注文を成立させ、失敗した場合は注文を取り消します。
6. 注文成立・取消の結果をCustomer Notification（顧客通知）処理に連携します。

注文受付後のInventory Reservation、Payment Confirmation、Customer Notificationは、RabbitMQを介して非同期に連携します。注文作成APIは後続処理の完了を待たずに応答します。

Ordering Contextからのメッセージ配送にはTransactional Outbox Patternを採用し、メッセージの重複配送や処理途中の障害が発生する可能性を前提として設計しています。これらの仕組みについては、ArchitectureおよびKey Design Decisionsで説明します。

状態遷移、不変条件、ドメインイベントの詳細は[Domain Design](docs/domain-design.md)を参照してください。

## 3. Architecture

### 3.1 System Architecture

```mermaid
flowchart TB
    Client["API Client"]

    subgraph App["Spring Boot Application"]
        direction LR
        Ordering["Ordering Context"]
        Inventory["Inventory Simulator"]
        Payment["Payment Simulator"]
        Notification["Notification Simulator"]
    end

    subgraph Infra["Infrastructure"]
        direction LR
        DB[("PostgreSQL")]
        MQ[("RabbitMQ")]
    end

    Client -->|HTTP| Ordering

    App ~~~ Infra

    Ordering <--> DB
    Ordering <--> MQ
    Inventory <--> MQ
    Payment <--> MQ
    MQ --> Notification
```

本プロジェクトは、Ordering、Inventory、Payment、Notificationの業務上の責務をモジュール単位で分離した**モジュラモノリス**として構築しています。各モジュールは、単一のSpring Bootアプリケーション内で動作します。

**Ordering Context**を主な実装対象とし、注文状態の管理、非同期メッセージング、整合性制御、障害検出、および注文状況参照を担当します。

Inventory、Payment、Notificationは、外部コンテキストに相当する機能をSimulatorとして簡略化しています。Ordering Contextと各Simulatorは直接呼び出しを行わず、RabbitMQを介して非同期に連携します。

### 3.2 Application Structure

Ordering Contextでは、クリーンアーキテクチャの考え方を取り入れ、以下のレイヤーに責務を分離しています。

| Layer | Responsibility |
|---|---|
| Domain | Order集約、値オブジェクト、状態遷移、不変条件、ドメインイベント |
| Application | ユースケースの調整、結果メッセージの処理、Outbox / Inbox、並行更新制御、異常検出、Query Service |
| Infrastructure | JPA / jOOQによる永続化、RabbitMQ連携、スケジューリング、ID生成 |
| Presentation | REST API、入力検証、レスポンス変換、エラーハンドリング |

Domain層とApplication層を中心に依存関係を内側へ向け、外部技術への依存はApplication層のPortとInfrastructure層のAdapterによって分離しています。

詳細は[Application Design](docs/application-design.md)を参照してください。

## 4. Key Design Decisions

### 4.1 Transactional Outbox and Inbox

注文状態のDB更新とRabbitMQへのメッセージ送信は、単一のDBトランザクションでは原子的に実行できず、一方だけが成功する可能性があります。

この問題に対して、注文状態の更新とOutboxMessageの保存を同一DBトランザクションで行うTransactional Outbox Patternを採用し、OutboxPublisherが後からRabbitMQへ配送する構成としています。

DBとRabbitMQをまたぐ分散トランザクションは採用せず、メッセージ配送は**at-least-once**を前提としています。重複配送に対しては、Ordering Contextの受信処理でProcessedMessageを記録し、同一メッセージの重複処理を防止します。

また、Outboxの配送処理をメッセージ単位のトランザクションに分離し、一部のメッセージの処理失敗が、他のメッセージのDB更新に影響しない構成としています。

関連ADR：

- [ADR 004: Process outbox messages with per-message transaction](docs/adr/004-process-outbox-messages-with-per-message-transaction.md)

### 4.2 Concurrency Control

**Orderの並行更新制御**

同一注文に対する結果メッセージが並行して処理される場合、注文状態の更新が競合する可能性があります。

このため、JPAの楽観ロックを採用し、競合時には別トランザクションで最新状態を再取得して処理をリトライします。楽観ロックに使用するversionは永続化層で管理し、Orderドメインモデルには持ち込まない設計としています。

**OutboxPublisherの複数インスタンス実行**

複数のOutboxPublisherが同じメッセージを処理しないよう、PostgreSQLの`FOR UPDATE SKIP LOCKED`を使用して取得時の競合を防ぎ、取得したメッセージを`PROCESSING`状態に変更します。RabbitMQへの配送中はDBの行ロックを保持しません。

また、インスタンスの停止などによって`PROCESSING`状態のまま滞留したメッセージは、一定時間後に`PENDING`へ戻して再処理します。

このとき、古い処理が実際には継続していた場合、新旧の処理試行が並行する可能性があります。そこで、処理試行ごとにProcessing Tokenを生成し、現在のTokenと一致する場合にのみDB更新を許可することで、古い処理結果による上書きを防ぎます。

ただし、Processing TokenはRabbitMQへの重複送信を防ぐものではありません。重複配送はat-least-onceの前提として許容し、受信側の冪等性制御で対処します。

関連ADR：

- [ADR 003: Keep JPA version out of order domain model](docs/adr/003-keep-jpa-version-out-of-order-domain-model.md)
- [ADR 006: Support multi-instance OutboxPublisher with processing token fencing](docs/adr/006-support-multi-instance-outbox-publisher-with-processing-token-fencing.md)

### 4.3 Failure Detection and Inspection View

非同期処理では、メッセージ配送の失敗、不正・矛盾したメッセージの受信、注文処理の停滞などが発生する可能性があります。

これらの問題を検出し、運用者による原因調査を支援するため、`OrderInspectionView`を設けています。問題の種類に加え、関連メッセージID、エラー内容、推奨対応などを必要に応じて記録し、運用者向けQueryから参照できる構成です。

主な検出対象は以下のとおりです。

| Issue Type | Description |
|---|---|
| `OUTBOX_PUBLISH_FAILED` | Outboxメッセージの配送が規定回数失敗 |
| `INVALID_MESSAGE` | 不正な結果メッセージのうち、問題情報を記録可能なもの |
| `CONFLICTING_MESSAGE` | 現在の注文状態と矛盾する結果メッセージ |
| `STUCK_ORDER` | 注文が中間状態に一定時間以上留まっている |

注文状態の正本はOrder集約が管理し、Inspection Viewは業務状態とは分離した運用上の問題を記録するモデルとしています。

`StuckOrderDetector`は定期的に注文の停滞を検出し、注文状態が進行した場合は後続の実行時に対応する`STUCK_ORDER`を解決済みに更新します。この解決処理には**結果整合性**を採用し、注文状態の更新と同期的に結合しない設計としています。

また、検出と解決は独立したトランザクションで実行し、複数インスタンスでの処理競合にはPostgreSQLの`FOR UPDATE SKIP LOCKED`を使用しています。同一の未解決Issueの重複登録は、DBの部分ユニークインデックスでも防止しています。

関連ADR：

- [ADR 005: Resolve stuck order inspections with eventual consistency](docs/adr/005-resolve-stuck-order-inspections-with-eventual-consistency.md)
- [ADR 007: Support multi-instance StuckOrderDetector with row locking](docs/adr/007-support-multi-instance-stuck-order-detector-with-row-locking.md)

### 4.4 Order State Transitions and Domain Events

Order集約は注文状態の遷移と不変条件を管理し、現在の状態で許可されない操作を拒否します。状態遷移に伴ってドメインイベントを発行し、後続処理との連携に利用します。

特に、`OrderConfirmed`や`OrderCancelled`は、通知などの後続処理を直接指示するのではなく、注文の成立・取消という業務上の事実として表現しています。

これにより、Order集約は注文状態の管理に責務を集中でき、イベントを受信する外部コンテキストが必要な処理を判断する構成としています。

関連ADR：

- [ADR 001: Represent order state facts as domain events](docs/adr/001-represent-order-state-facts-as-domain-events.md)

### 4.5 Query Design

注文状態の更新ではOrder集約を使用する一方、参照処理では利用者や用途によって必要な情報が異なります。このため、更新用Repositoryとは別にQuery専用のRepositoryとRead Modelを設け、参照処理を分離しています。

顧客向けと運用者向けでApplication Serviceを分割し、それぞれの取得条件や返却情報に応じたQueryを実装しています。更新にはJPA、参照にはjOOQを使用し、Order集約全体を復元せずに必要なデータを取得する構成です。

また、一覧APIには、大量のデータに対しても後続ページを効率的に取得できるよう、**Keyset Pagination**を採用しています。日時とIDを組み合わせたソートキーで取得順序を一意に定め、ページング用カーソルはopaqueな値としてAPIに公開しています。

## 5. Tech Stack

| Category | Technology |
|---|---|
| Language | Java 21 |
| Framework | Spring Boot 4.1 |
| Database | PostgreSQL 16 |
| Data Access | Spring Data JPA / Hibernate、jOOQ |
| Database Migration | Flyway |
| Messaging | RabbitMQ 3.13 |
| Testing | JUnit 5、Mockito、Testcontainers |
| Build | Gradle |
| Containerization | Docker / Docker Compose |
| CI | GitHub Actions |
| API Specification | OpenAPI 3.0.3 |

jOOQのコード生成には、Flyway Migrationを適用したPostgreSQLのスキーマを使用しています。

## 6. Getting Started

### 6.1 Prerequisites

DockerとDocker Composeが必要です。

アプリケーションのビルドはDocker内で実行するため、Docker Composeによる起動だけであれば、ホスト環境へのJDKやGradleの個別インストールは不要です。

ローカルでGradleのテストタスクを実行する場合は、Java 21とDocker環境が必要です。Gradle Wrapperはリポジトリに含まれています。

### 6.2 Start the Application

リポジトリを取得します。

```bash
git clone https://github.com/4hey/order-processing-platform.git
cd order-processing-platform
```

Docker Composeでアプリケーション、PostgreSQL、RabbitMQを起動します。

```bash
docker compose up --build -d
```

アプリケーションのビルド時には、一時的なPostgreSQLにFlyway Migrationを適用し、そのスキーマからjOOQのコードを生成したうえで、実行可能JARを生成します。

起動状況は以下で確認できます。

```bash
docker compose ps
docker compose logs -f app
```

アプリケーションの起動完了後、APIは`http://localhost:8080`から利用できます。動作確認には、第7章のAPIリクエスト例を使用してください。

### 6.3 Stop the Application

```bash
docker compose down
```

PostgreSQLとRabbitMQのデータを含めて削除する場合は、以下を実行します。

```bash
docker compose down -v
```

`-v`を指定するとCompose管理の永続化ボリュームも削除されるため、保存済みデータが不要な場合にのみ使用してください。

## 7. API Overview

顧客向けの注文作成・参照APIと、運用者向けの注文・Inspection参照APIを提供します。

| Method | Endpoint | Description |
|---|---|---|
| POST | `/orders` | 注文作成 |
| GET | `/customers/{customerId}/orders` | 顧客向け注文一覧 |
| GET | `/customers/{customerId}/orders/{orderId}` | 顧客向け注文詳細 |
| GET | `/operator/orders` | 運用者向け未完了注文一覧 |
| GET | `/operator/orders/{orderId}` | 運用者向け注文詳細 |
| GET | `/operator/inspections` | 未解決Inspection一覧 |

一覧APIでは`limit`と`cursor`を指定できます。レスポンスには`items`および次ページ取得用の`nextCursor`が含まれます。

### 7.1 Create an Order

```bash
curl -i -X POST "http://localhost:8080/orders" \
  -H "Content-Type: application/json" \
  -d '{
    "customerId": "customer-001",
    "paymentMethodId": "payment-method-001",
    "orderLines": [
      {
        "productId": "product-001",
        "quantity": 2
      }
    ]
  }'
```

レスポンス例（HTTP 201）：

```json
{
  "orderId": "a7b0c123-4567-489a-bcde-0123456789ab",
  "status": "AWAITING_INVENTORY_RESERVATION"
}
```

注文作成時点では、在庫確保と支払い確認は完了していません。

### 7.2 Customer Order Queries

注文作成レスポンスで返却された`orderId`を指定します。

```bash
# 注文作成レスポンスのorderIdを指定
ORDER_ID="a7b0c123-4567-489a-bcde-0123456789ab"

curl "http://localhost:8080/customers/customer-001/orders/${ORDER_ID}"
```

在庫確保と支払い確認が成功した場合、注文は最終的に`CONFIRMED`になります。

注文状態は非同期で更新されるため、取得タイミングによって中間状態が返されることがあります。

顧客に紐づく注文の一覧は、以下で取得できます。

```bash
curl "http://localhost:8080/customers/customer-001/orders?limit=20"
```

### 7.3 Operator Order and Inspection Queries

運用者向けAPIでは、未完了注文の一覧や注文詳細、未解決のInspection Viewを参照できます。

```bash
curl "http://localhost:8080/operator/orders?limit=20"
```

```bash
curl "http://localhost:8080/operator/inspections?limit=20"
```

注文詳細APIでは、対象注文に紐づく未解決Inspection情報も取得できます。

APIのリクエスト・レスポンス、エラー形式、ページネーションの詳細は[OpenAPI Specification](docs/openapi.yaml)を参照してください。

**注意：本ポートフォリオには認証・認可を実装していません。顧客向けと運用者向けのエンドポイントは分離されていますが、実際のアクセス制御は行われません。**

## 8. Testing

テストは、単体テスト、結合テスト、E2Eテストに分けて実装しています。

### 8.1 Unit Tests

JUnit 5とMockitoを使用し、ドメインモデル、Application Service、メッセージ変換、各種コンポーネントなどの振る舞いを検証します。

主な検証対象：

- Order集約の状態遷移と不変条件
- 在庫確保結果・支払い確認結果の反映
- 異常・矛盾メッセージの処理
- 楽観ロック競合時のリトライ
- Query Serviceの振る舞い

### 8.2 Integration Tests

Testcontainersを使用し、PostgreSQLやRabbitMQと連携する処理を検証します。

主な検証対象：

- Repositoryによる永続化とQuery
- OutboxMessageの保存・配送・状態管理
- ProcessedMessageによる重複処理防止
- 並行処理、Processing Tokenによる競合制御、トランザクション境界
- Inspection Viewの記録とStuck Orderの検出
- RabbitMQ Listenerとの連携

### 8.3 Run Unit and Integration Tests

ローカルで実行する場合は、最初にjOOQのコード生成を行います。

```bash
./gradlew jooqCodegen
./gradlew test
```

`jooqCodegen`はTestcontainersを用いて一時的なPostgreSQLを起動し、Flyway Migrationを適用したスキーマからjOOQのコードを生成します。

テストでもTestcontainersを使用するため、Dockerが利用可能である必要があります。

### 8.4 E2E Tests

E2Eテストでは、Docker Composeで起動したアプリケーションに対してHTTPリクエストを送信し、注文作成から最終状態への遷移を検証します。

以下の3シナリオを実装しています。

| Scenario | Expected Result |
|---|---|
| 在庫確保・支払い確認が成功 | `CONFIRMED` |
| 在庫確保に失敗 | `CANCELLED` / `INVENTORY_SHORTAGE` |
| 支払い確認に失敗 | `CANCELLED` / `PAYMENT_FAILED` |

非同期処理の完了を固定時間の待機で判断するのではなく、一定間隔で注文詳細APIをポーリングし、最終状態に到達したことを確認します。

#### E2E Environment

E2E専用のCompose設定を適用して起動します。

```bash
docker compose -p order-processing-e2e \
  -f compose.yaml \
  -f compose.e2e.yaml \
  up --build -d
```

`compose.e2e.yaml`では、Inventory / Payment Simulatorに対して、特定の入力で失敗する設定を追加します。

テスト実行前に、アプリケーションの起動が完了していることを確認してください。

E2E専用のGradleタスクを実行します。

```bash
./gradlew e2eTest
```

既定の接続先は`http://localhost:8080`です。別の接続先を使用する場合は、Gradleプロパティまたは環境変数で指定できます。

テスト終了後、E2E用の環境とデータを削除する場合：

```bash
docker compose -p order-processing-e2e \
  -f compose.yaml \
  -f compose.e2e.yaml \
  down -v
```

`-p`でComposeプロジェクト名を分離しているため、E2E用のボリュームを通常の環境から区別できます。ただし、アプリケーションはホストの8080番ポートを使用するため、通常環境との同時起動にはポートの競合に注意してください。

### 8.5 Continuous Integration

GitHub Actionsでは、以下を実行します。

- jOOQコード生成
- Gradle `test`タスクによるテスト
- Docker Compose設定の検証
- アプリケーションのDockerイメージビルド

E2EテストはGitHub Actionsのワークフローには含めず、起動済みのアプリケーションに対して専用タスクで実行する構成としています。

CIの詳細は[Java CI Workflow](.github/workflows/java-ci.yml)を参照してください。

## 9. Scope & Limitations

本プロジェクトは、注文処理におけるバックエンド設計、非同期連携、整合性制御、および問題検出を主な対象としています。

そのため、以下の機能は実装対象外としています。

| Area | Limitation |
|---|---|
| Authentication / Authorization | IdP、JWT検証、ユーザー認証、アクセス制御は未実装 |
| Inventory | 実在庫数・予約状態の永続化、確保済み商品の解放は未実装 |
| Payment | 外部決済サービスとの接続、実際の支払い処理は未実装 |
| Notification | 実際のメール・SMS等の送信は行わず、ログ出力でシミュレート |
| Service Deployment | Inventory / Payment / Notificationを独立サービスとしてデプロイしない |
| Manual Recovery | 運用者によるメッセージの手動再送、Inspection Viewの手動解決などの復旧操作APIは未実装 |
| Order Operations | 注文内容変更、部分成立、顧客都合の途中取消などは対象外 |
| Fulfillment | 出荷、配送、返品、返金などの後続業務は対象外 |
| User Interface | 顧客向け・運用者向けUIは未実装 |

また、Simulatorは非同期連携の振る舞いを確認するための簡略実装であり、実際の外部サービスと同等の信頼性や業務機能を備えるものではありません。

本プロジェクトは本番運用可能なECシステム全体を提供することを目的としておらず、これらの実装範囲を限定することで、Ordering Contextの設計と検証に重点を置いています。

## 10. Documentation

設計方針や実装上の判断は、以下のドキュメントに整理しています。

### Domain and Application Design

| Document | Description |
|---|---|
| [Domain Assumptions](docs/domain-assumptions.md) | 注文処理に関する業務前提と制約 |
| [Ubiquitous Language](docs/ubiquitous-language.md) | ドメイン内で使用する業務用語 |
| [Use Cases](docs/use-case.md) | 顧客・運用者のユースケース |
| [Context Map](docs/context-map.md) | サブドメインとコンテキストの境界・関係 |
| [Domain Design](docs/domain-design.md) | Order集約、状態遷移、不変条件、ドメインイベント |
| [Application Design](docs/application-design.md) | Application Service、Port、非同期連携、トランザクション境界 |
| [Database Design](docs/database-design.md) | テーブル、制約、インデックス、永続化設計 |
| [OpenAPI Specification](docs/openapi.yaml) | REST APIの仕様 |

### Architecture Decision Records

設計上の重要な選択について、背景、判断、結果、代替案をADRとして記録しています。

| ADR | Decision |
|---|---|
| [ADR 001](docs/adr/001-represent-order-state-facts-as-domain-events.md) | 注文成立・取消を表すドメインイベントを業務上の事実として表現する |
| [ADR 002](docs/adr/002-place-ordering-async-components-inside-ordering-context.md) | Ordering固有の非同期処理コンポーネントをOrdering Context内に配置する |
| [ADR 003](docs/adr/003-keep-jpa-version-out-of-order-domain-model.md) | JPAのversionをドメインモデルから分離する |
| [ADR 004](docs/adr/004-process-outbox-messages-with-per-message-transaction.md) | Outbox処理をメッセージ単位のトランザクションに分離する |
| [ADR 005](docs/adr/005-resolve-stuck-order-inspections-with-eventual-consistency.md) | Stuck OrderのInspection解決を結果整合性で扱う |
| [ADR 006](docs/adr/006-support-multi-instance-outbox-publisher-with-processing-token-fencing.md) | Processing Tokenによる複数インスタンスのOutbox処理制御 |
| [ADR 007](docs/adr/007-support-multi-instance-stuck-order-detector-with-row-locking.md) | 行ロックによる複数インスタンスのStuckOrderDetector処理制御 |
