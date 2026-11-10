# Application Design

## 1. 目的

この文書は、Ordering Context のドメインモデルを、アプリケーション層のユースケース、トランザクション境界、非同期メッセージング、読み取り処理、および運用上の問題検出に接続するための設計を定義する。

`domain-design.md` では、`Order` 集約の責務、状態遷移、不変条件、ドメインイベント、および顧客・運用者による注文状況確認に関する読み取り要求を定義した。

本書では、それらを利用して、以下をどのように実現するかを扱う。

- 注文作成
- 商品確保結果の反映
- 支払い確認結果の反映
- 顧客による注文状況確認
- 運用者による注文状況、および問題・停滞の確認
- 配送対象 DomainEvent の Outbox 保存
- RabbitMQ を利用したコンテキスト間の非同期連携
- 外部結果メッセージの重複・矛盾・不正の扱い
- 同一 `Order` に対する並行更新の制御
- stuck order の検出
- Inspection View への問題・停滞情報の記録
- 注文成立・取消後の後続処理への接続

---

## 2. 対象範囲

本書では、Ordering Context のドメインモデルを実行するために必要なアプリケーション設計を扱う。

主な対象は以下である。

- Application Service / Application Component の責務と処理の調整
- Repository や message broker など、Application 層から外部へ接続するための Port
- トランザクション境界、冪等性、並行更新制御、非同期メッセージ配送などのアプリケーション上の整合性設計
- Inventory / Payment / Notification Simulator との連携方法
- 顧客・運用者向けの注文状況参照、および問題・停滞情報の扱い

本書では、以下の具体的な実装詳細は扱わない。

- REST API の endpoint、request、response の詳細
- DB テーブルおよびカラムの詳細
- Spring Data JPA の mapping 詳細
- migration SQL
- Docker Compose の詳細
- 運用者向け画面 UI
- 顧客向け画面 UI

REST API の具体的な仕様は `docs/openapi.yaml` で扱う。

DB テーブル、永続化属性、index などの具体的な設計は `docs/database-design.md` で扱う。

RabbitMQ の exchange、queue、routing key については、コンテキスト間の契約や責務を明確にするために本書でも扱う。Spring AMQP による具体的な設定方法は実装で扱う。

---

## 3. 前提

本プロジェクトは、注文処理を題材としたバックエンドポートフォリオである。

`domain-assumptions.md` から `domain-design.md` までは、Inventory Context、Payment Context、Notification Context を含む注文処理の業務上のモデルを扱っている。

本章では、その業務モデルをアプリケーションとして実現する際に想定するシステム上の前提と、本ポートフォリオにおける実装範囲を定義する。

本プロジェクトでは、実運用を想定したすべての機能や周辺システムを本格的に実装することを目的としない。

Ordering Context を中心的な実装対象とし、Inventory Context、Payment Context、Notification Context は、Ordering Context との境界および非同期連携を確認するための Simulator として簡略化して実装する。

また、認証・認可などの周辺機能についても、本来想定する構成を明示したうえで、本ポートフォリオの目的に応じて実装範囲を調整する。

### 3.1 認証・認可

#### 3.1.1 実運用で想定する構成

実運用では、顧客および運用者の認証は Ordering Context の外部にある Identity Provider / Authorization Server が担う構成を想定する。

利用者の認証後、Identity Provider / Authorization Server は Access Token を発行する。

顧客または運用者が利用する Client は、Ordering Context の HTTP API を呼び出す際に、Access Token を HTTP リクエストの `Authorization` header に Bearer Token として付与する。

Ordering Context の HTTP API は Resource Server として Access Token を受け取り、その署名、発行者、有効期限などを検証する。

Access Token には JWT を利用し、検証に成功した JWT から認証済みの利用主体と、その主体に付与された権限を取得する。

概念上の構成は以下とする。

```text
顧客 / 運用者
  -> Client
  -> Identity Provider / Authorization Server
  -> Access Token

Client
  -> Authorization: Bearer <Access Token>
  -> Ordering Context の HTTP API

Ordering Context
  -> JWT validation
  -> authenticated principal / authorities
  -> application processing
```

顧客向けと運用者向けの HTTP API は、エンドポイントを分けて提供する。各 API へのアクセス可否は、認証済み主体の識別情報および権限に基づいて判断する。

顧客向け処理では、注文処理に必要な顧客識別子を認証済み主体から取得する。また、注文などの業務リソースを参照・操作する際は、対象リソースとの関係に基づいてアクセス可否を判断する。

運用者向け処理では、認証済み主体に付与された権限に基づいて、運用者向け機能へのアクセスを制御する。

Spring Boot においては、Spring Security の Resource Server 機能を利用して Bearer JWT を検証し、認証済み主体および権限をアプリケーションへ提供する構成を想定する。

#### 3.1.2 本ポートフォリオでの実装範囲

本ポートフォリオでは、Ordering Context の注文処理、非同期メッセージング、整合性制御、および問題・停滞の検出を主な実装対象とする。

そのため、以下は実装対象外とする。

- Identity Provider / Authorization Server
- ユーザー登録およびログイン処理
- Access Token の発行および更新
- Spring Security Resource Server による JWT の検証
- 認証済み主体および権限に基づく実際のアクセス制御

認証および JWT の検証を実装しないため、本ポートフォリオではリクエストから認証済み主体の情報を取得できない。そのため、実運用では認証済み主体から取得する customerId を、注文作成時はリクエストボディから、顧客向け注文詳細・一覧参照時はパスパラメータから受け取る。

また、顧客向けと運用者向けの HTTP API は、実運用で想定する構成と同様にエンドポイントを分けて提供する。ただし、認証・認可を実装しないため、利用者の権限や対象注文との関係に基づくアクセス制御は行わない。

これらは、注文処理や非同期連携の実装に重点を置くための本ポートフォリオにおける実装スコープの調整であり、実運用で想定する認証・認可の構成を変更するものではない。

---

### 3.2 Ordering Context

Ordering Context では、主に以下を実装する。

- 注文作成
- 選択された支払い方法を含む `Order` 集約の管理
- 商品確保結果の反映
- 支払い確認結果の反映
- Outbox による配送予定メッセージの永続化
- RabbitMQ を利用した非同期連携
- ProcessedMessage による受信側冪等性
- 楽観ロックによる同一注文への並行更新制御
- 外部結果の矛盾・不正の検出
- stuck order の検出
- 問題・停滞情報の Inspection View への記録
- 顧客および運用者による注文状況確認

Ordering Context は、Inventory、Payment、Notification の内部モデルを直接利用しない。

また、各 Simulator の Application Service を直接呼び出さず、コンテキスト間の連携には RabbitMQ message を利用する。

```text
Ordering
  -> Outbox
  -> OutboxPublisher
  -> RabbitMQ
  -> Inventory / Payment / Notification Simulator
```

Inventory Simulator および Payment Simulator から Ordering Context への結果通知についても RabbitMQ message を利用する。

---

### 3.3 Inventory Simulator

業務上の Inventory Context は、商品の確保、および必要に応じた確保済み商品の解放を担う。

特に、すべての商品を確保した後に支払い確認に失敗した場合は、確保済み商品を解放する必要がある。

ただし、本プロジェクトの Inventory Simulator では、本格的な在庫管理は実装しない。

初期実装では、以下に限定する。

- `InventoryReservationRequired` を受信する
- 商品確保成功または商品確保失敗をシミュレートする
- 商品確保結果を Ordering Context へ返す
- 在庫数や予約状態を永続化しない
- 確保済み商品の解放を実装しない

したがって、支払い確認失敗時に商品解放が必要になるという業務ルールは維持するが、実際の商品解放処理は本プロジェクトの実装対象外とする。

---

### 3.4 Payment Simulator

注文受付時点で、顧客が注文に利用する支払い方法は選択済みであるものとする。

Ordering Context は、注文に対して選択された支払い方法を識別する `PaymentMethodId` を保持し、商品確保成功後の支払い確認に利用する。

Payment Context との連携では、対象注文、対象顧客、および選択された支払い方法を識別できる情報を渡す。

実際の決済処理では、外部決済サービスとの連携や、支払い方法によって追加の顧客操作・認証を要求する場合がある。

ただし、本プロジェクトでは、注文受付時点で支払い方法が利用可能な状態にあり、支払い確認時に追加の顧客操作を必要としないケースのみを扱う。

初期実装の Payment Simulator では、以下に限定する。

- `PaymentConfirmationRequired` を受信する
- 対象注文、対象顧客、および選択された支払い方法を識別する
- 支払い確認成功または支払い確認失敗をシミュレートする
- 支払い確認結果を Ordering Context へ返す
- 実際の決済サービスには接続しない
- 追加認証を伴う支払いフローは実装しない
- 支払い方法の登録・変更・管理は実装しない

支払い確認失敗は、注文成立に必要な支払い上の条件が満たされていないという業務上の結果を表す。

一方、RabbitMQ 障害や一時的なシステム障害など、支払い確認処理を完了できなかったこと自体を支払い確認失敗とは扱わない。

---

### 3.5 Notification Simulator

業務上は、注文成立または注文取消後に、その結果を顧客へ知らせる必要がある。

顧客への連絡成功・失敗によって、成立または取消という注文上の判断は変更しない。

また、顧客への連絡結果を Ordering Context へ連携する必要があるかは、上流のドメイン設計では確定していない。

本プロジェクトの Notification Simulator では、以下に限定する。

- `OrderConfirmed` または `OrderCancelled` を受信する
- 対象顧客への連絡をシミュレートする
- 実際の email、SMS、push notification などの外部通知サービスには接続しない
- 通知状態を永続化しない
- Inbox / Outbox を持たない
- 通知成功・通知失敗の結果メッセージを Ordering Context へ返さない

初期実装では通知処理を成功扱いとし、ログ出力によってシミュレートする。

これは、顧客への連絡結果を Ordering Context へ返す必要がないという業務判断ではなく、本プロジェクトにおける実装スコープの縮小である。

---

### 3.6 注文状況確認と Inspection View

注文状態の正本は `Order` 集約が管理する。

顧客向け注文状況確認では、顧客が自分の注文の現在状態を確認できるようにする。

運用者向け注文状況確認では、成立済み、取消済み、処理途中を含む対象注文の現在状態を確認できるようにする。

問題または停滞が存在する場合は、それらを運用者が確認できるようにする。

Inspection View は、注文状態の正本を複製するための非同期 projection とはしない。

Inspection View には、非同期処理中に検出した問題や停滞など、運用者が確認すべき情報を記録する。

したがって、正常な注文を含む注文状況確認と、問題・停滞を記録する Inspection View は役割を区別する。

具体的な読み取りモデル、取得 API、および提供する属性は後続の設計で扱う。

---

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
- 顧客向けの注文詳細・一覧参照に必要な情報を取得する
- 運用者向けの注文詳細・一覧参照に必要な情報を取得する
- 運用者向けの Inspection 一覧参照に必要な情報を取得する

Application Service は以下を行わない。

- RabbitMQ に直接 publish しない
- Inventory / Payment / Notification の具象処理を直接呼ばない
- `Order` 集約の内部状態を直接変更しない
- 通知結果や商品解放結果を `Order` 集約へ反映しない
- メッセージ配送の retry 制御を直接持たない
- 楽観ロック競合の retry loop を transaction 内部に持たない
- Inspection View を注文状態の正本として扱わない

---

## 5. 主要な Application Service / Application Component

Ordering Context では、以下の Application Service を用意する。

```text
CreateOrderService
HandleInventoryReservationResultService
HandlePaymentConfirmationResultService
CustomerOrderQueryService
OperatorOrderQueryService
OperatorInspectionQueryService
```

また、外部 result message の処理や並行更新制御には、以下の Application Component を使用する。

```text
InventoryReservationResultHandler
PaymentConfirmationResultHandler
OptimisticLockRetryExecutor
```

各 Application Service / Application Component の責務、処理フロー、および利用する Repository について、以下に示す。

### 5.1 CreateOrderService

`CreateOrderService` は、顧客からの注文作成要求を処理する。

注文作成要求には、少なくとも以下を含める。

- 顧客ID
- 注文行
- 選択された支払い方法を識別するID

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

注文作成ユースケースでは、同一トランザクション内で `InventoryReservationRequired` まで発生させるため、外部 Simulator への配送対象は `InventoryReservationRequired` とする。

---

### 5.2 HandleInventoryReservationResultService

`HandleInventoryReservationResultService` は、Inventory Simulator から返ってきた商品確保結果を Ordering Context に反映する。

受信する結果は以下である。

```text
InventoryReservationSucceeded
InventoryReservationFailed
```

`InventoryReservationFailed` は、注文に必要な商品を必要数量分確保できなかったという業務上の結果を表す。

Inventory Simulator の処理自体を完了できなかった場合や、RabbitMQ などの技術的な問題によって結果を取得できなかった場合を `InventoryReservationFailed` として扱わない。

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

商品確保成功を反映した結果として `ItemsReserved` と `PaymentConfirmationRequired` が発生する場合、初期実装で OutboxMessage に変換するのは `PaymentConfirmationRequired` のみである。

`ItemsReserved` は Ordering Context 内部で発生した業務上の事実であり、外部 Simulator へ配送する必要がないためである。

`PaymentConfirmationRequired` では、注文に保持されている選択済みの支払い方法を識別できる必要がある。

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

---

### 5.3 HandlePaymentConfirmationResultService

`HandlePaymentConfirmationResultService` は、Payment Simulator から返ってきた支払い確認結果を Ordering Context に反映する。

受信する結果は以下である。

```text
PaymentConfirmationSucceeded
PaymentConfirmationFailed
```

`PaymentConfirmationFailed` は、注文成立に必要な支払い上の条件が満たされていなかったという業務上の結果を表す。

Payment Simulator の処理自体を完了できなかった場合や、RabbitMQ などの技術的な問題によって結果を取得できなかった場合を `PaymentConfirmationFailed` として扱わない。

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

支払い確認成功により注文が成立した場合、`OrderConfirmed` が発生する。

`OrderConfirmed` は Notification Simulator へ配送し、顧客への成立連絡をシミュレートする。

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

支払い確認失敗により注文が取り消された場合、`OrderCancelled` が発生する。

`OrderCancelled` は Notification Simulator へ配送し、顧客への取消連絡をシミュレートする。

また、業務上は支払い確認失敗時に確保済み商品の解放が必要である。

ただし、本プロジェクトの Inventory Simulator は在庫予約状態を保持しないため、商品解放処理は実装しない。

---

### 5.4 注文状況参照

注文状況参照は、注文状態を変更しない読み取り処理として扱う。

顧客向けと運用者向けでは参照目的および提供する情報が異なるため、以下の Application Service を用意する。

```text
CustomerOrderQueryService
OperatorOrderQueryService
OperatorInspectionQueryService
```

注文状態の正本は `Order` 集約が管理する。

参照処理では `Order` 集約を再構築せず、永続化された注文情報から必要な属性を取得し、用途別の Read Model にマッピングする。

このため、更新系の `OrderRepository` とは別に、読み取り専用の `OrderQueryRepository` を設ける。

`OrderQueryRepository` は顧客向けと運用者向けで共有するが、それぞれのユースケースに対応する取得メソッドを分離する。

また、注文に紐づく問題だけでなく、注文を特定できない問題も一覧で確認できるようにするため、Inspection View の一覧参照には `OrderInspectionQueryRepository` を使用する。

#### 5.4.1 CustomerOrderQueryService

`CustomerOrderQueryService` は、顧客が自分の注文の現在状態および注文内容を確認するための参照要求を処理する。

注文IDを指定した詳細参照と、顧客に紐づく注文一覧の参照を提供する。

どちらの参照でも `customerId` を使用する。実運用では認証済み主体から取得するが、本ポートフォリオでは認証・認可を実装しないため、リクエストから受け取る。

**注文詳細参照**

注文詳細参照では、`customerId` と `orderId` を指定して対象注文を取得する。

`OrderQueryRepository` から対象注文の情報を取得し、顧客向けの Read Model である `CustomerOrderView` を返す。

処理フローは以下である。

```text
CustomerOrderQueryService
  -> OrderQueryRepository.findCustomerOrder(customerId, orderId)
  -> CustomerOrderView
```

`CustomerOrderView` は以下の属性を持つ。

```text
CustomerOrderView
  orderId
  paymentMethodId
  orderLines
  status
  statusChangedAt
  cancellationReason
```

`orderLines` には、注文に含まれるすべての OrderLine の業務上の属性を含める。

`cancellationReason` は、注文状態が `CANCELLED` の場合のみ設定する。

対象注文が存在しない場合、または指定された `customerId` に紐づかない場合は、取得結果なしとして扱う。

**注文一覧参照**

注文一覧参照では、指定された `customerId` に紐づくすべての注文を取得する。

注文状態による絞り込みは行わず、成立済み、取消済み、処理途中の注文を含める。

処理フローは以下である。

```text
CustomerOrderQueryService
  -> OrderQueryRepository.findCustomerOrders(customerId, cursor, fetchLimit)
  -> List<CustomerOrderSummaryView>
  -> items / nextCursor
```

一覧用の Read Model には、詳細参照より少ない属性を持つ `CustomerOrderSummaryView` を使用する。

```text
CustomerOrderSummaryView
  orderId
  status
  createdAt
  statusChangedAt
```

取得順序は以下とする。

```text
createdAt DESC
orderId DESC
```

新しく作成された注文を先に表示する。

同じ `createdAt` を持つ注文が複数存在する場合でも順序が確定するように、`orderId` を第2ソートキーとする。

顧客向けの注文詳細および一覧参照では、Inspection View に記録された運用上の問題・停滞情報は提供しない。

#### 5.4.2 OperatorOrderQueryService

`OperatorOrderQueryService` は、運用者が注文の現在状態、注文内容、および関連する問題・停滞情報を確認するための参照要求を処理する。

注文IDを指定した詳細参照と、処理が完了していない注文一覧の参照を提供する。

**注文詳細参照**

`OrderQueryRepository` から対象注文の情報と、それに関連する未解決の Inspection View を取得し、運用者向けの Read Model である `OperatorOrderView` を返す。

処理フローは以下である。

```text
OperatorOrderQueryService
  -> OrderQueryRepository.findOperatorOrder(orderId)
  -> OperatorOrderView
```

`OperatorOrderView` は以下の属性を持つ。

```text
OperatorOrderView
  orderId
  paymentMethodId
  orderLines
  status
  statusChangedAt
  cancellationReason
  inspectionIssues: List<InspectionIssueView>
```

注文に関する属性は `CustomerOrderView` と同じものを提供する。

`inspectionIssues` には、対象注文に関連する未解決の Inspection View を含める。

`InspectionIssueView` は以下の属性を持つ。

```text
InspectionIssueView
  id
  issueType
  issueReason
  eventType
  outboxMessageId
  messageId
  consumerName
  publishFailureCount
  lastError
  detectedAt
  suggestedAction
```

Inspection View は `resolved = false` のもののみを取得するため、`resolved` および `resolvedAt` は `InspectionIssueView` に含めない。

また、`issueKey` は問題の識別・重複防止に使用する内部属性であるため、返却対象から除外する。

問題種別によって値が存在しない属性は null とし、JSONレスポンスでは null 属性を省略する。

対象注文に未解決の Inspection View が存在しない場合、`inspectionIssues` は空の List とする。

対象注文が存在しない場合は、取得結果なしとして扱う。

注文の現在状態は注文情報から取得し、Inspection View から復元しない。

**注文一覧参照**

運用者向け注文一覧では、処理が完了していない注文を取得する。

対象となる注文状態は以下とする。

```text
RECEIVED
AWAITING_INVENTORY_RESERVATION
AWAITING_PAYMENT_CONFIRMATION
```

`CONFIRMED` および `CANCELLED` の注文は一覧対象から除外する。

処理対象を固定するため、リクエストによる注文状態の絞り込みは提供しない。

処理フローは以下である。

```text
OperatorOrderQueryService
  -> OrderQueryRepository.findIncompleteOrders(cursor, fetchLimit)
  -> List<OperatorOrderSummaryView>
  -> items / nextCursor
```

一覧用の Read Model には `OperatorOrderSummaryView` を使用する。

```text
OperatorOrderSummaryView
  orderId
  status
  createdAt
  statusChangedAt
  hasUnresolvedIssue
```

`hasUnresolvedIssue` は、対象注文に関連する `resolved = false` の Inspection View が1件以上存在する場合に `true` とする。

取得順序は以下とする。

```text
createdAt ASC
orderId ASC
```

作成日時が古い注文から取得し、長時間処理が完了していない可能性のある注文を先に確認できるようにする。

同じ `createdAt` を持つ注文については、`orderId` で順序を確定する。

#### 5.4.3 OperatorInspectionQueryService

`OperatorInspectionQueryService` は、運用者が注文処理中に検出された未解決の問題・停滞を一覧で確認するための参照要求を処理する。

`OrderInspectionQueryRepository` から `resolved = false` の Inspection View を取得し、一覧用の Read Model である `InspectionIssueSummaryView` を返す。

注文IDによる絞り込みは行わない。

Inspection View には、不正なメッセージの受信など、対象注文を特定できない問題も記録される。そのため、`orderId` が null のレコードも一覧対象に含める。

処理フローは以下である。

```text
OperatorInspectionQueryService
  -> OrderInspectionQueryRepository.findUnresolvedIssues(cursor, fetchLimit)
  -> List<InspectionIssueSummaryView>
  -> items / nextCursor
```

`InspectionIssueSummaryView` は以下の属性を持つ。

```text
InspectionIssueSummaryView
  id
  orderId
  orderStatus
  issueType
  issueReason
  detectedAt
```

`orderStatus` は、Inspection View に保存された問題検出時点の注文状態を表す。

問題検出時に注文状態を取得できなかった場合は、`orderStatus` を null とする。

取得順序は以下とする。

```text
detectedAt ASC
id ASC
```

検出日時が古い問題から取得し、未解決のまま長期間残っている問題を先に確認できるようにする。

同じ `detectedAt` を持つ問題については、`id` で順序を確定する。

なお、`resolved = false` は Inspection View が未解決として記録されていることを表す。問題検出後に注文状態などが変化していても、Inspection View の解消処理が行われるまでは一覧に残る場合がある。

#### 5.4.4 一覧参照のページネーション

3種類の一覧参照には、Keyset Pagination に基づくカーソル方式を使用する。

リクエストでは以下を受け取る。

```text
limit
cursor（省略可能）
```

`limit` は1ページで返す最大件数を指定する。

`cursor` は次の取得位置を指定するための不透明な文字列とし、初回取得では省略する。

レスポンスは以下の構造とする。

```text
items
nextCursor
```

`items` には取得した一覧用 Read Model を格納する。

次ページが存在する場合は `nextCursor` を設定し、存在しない場合は null とする。

ページ境界を判定するため、Repository からは要求件数より1件多い `limit + 1` 件を取得する。

取得件数が `limit` を超える場合は、返却対象を先頭の `limit` 件とし、返却した最後のレコードのソートキーから次のカーソルを生成する。

カーソルに含めるソートキーは以下とする。

```text
顧客向け注文一覧
  createdAt
  orderId

運用者向け注文一覧
  createdAt
  orderId

運用者向けInspection一覧
  detectedAt
  id
```

カーソルはこれらの値を Base64URL 形式でエンコードした文字列とする。

次ページの取得では、カーソルに含まれるソートキーを条件として、前ページの最終レコードより後に位置するレコードを検索する。

降順の顧客向け注文一覧では、カーソルのソートキーより小さい値を取得する。

昇順の運用者向け注文一覧およびInspection一覧では、カーソルのソートキーより大きい値を取得する。

なお、複数ページにわたる参照で同一時点のスナップショットを保証するものではない。ページ間で注文状態やInspection Viewの解消状態が変化した場合、各ページは取得時点のデータに基づいて返される。

カーソルの形式およびリクエスト・レスポンスの具体的な仕様は `docs/openapi.yaml` で定義する。

---

### 5.5 Result Handler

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

---

### 5.6 OptimisticLockRetryExecutor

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

---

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

`findById(...)` は、注文状態を更新する Application Service など、`Order` 集約を必要とする処理で利用する。注文状況参照には、読み取り専用の Query Repository を使用する。

`OrderRepository` は ID 採番を行わない。

ID 採番は `OrderIdGenerator` の責務とする。

永続化実装では、同一 `Order` への並行更新を検出するため、`orders.version` による楽観ロックを利用する。

楽観ロックの詳細なカラム定義は `docs/database-design.md` に記載する。

---

### 6.2 OrderQueryRepository

`OrderQueryRepository` は、顧客向けおよび運用者向けの注文状況参照に必要な情報を取得する。

`OrderRepository` が `Order` 集約の取得・保存を担うのに対し、`OrderQueryRepository` は参照に必要な属性のみを取得し、用途別の Read Model にマッピングする。

顧客向けと運用者向けで Repository を共有するが、取得する情報が異なるため、メソッドを分離する。

```java
public interface OrderQueryRepository {
    Optional<CustomerOrderView> findCustomerOrder(
        CustomerId customerId,
        OrderId orderId
    );

    Optional<OperatorOrderView> findOperatorOrder(OrderId orderId);

    List<CustomerOrderSummaryView> findCustomerOrders(
        CustomerId customerId,
        OrderListCursor cursor,
        int fetchLimit
    );

    List<OperatorOrderSummaryView> findIncompleteOrders(
        OrderListCursor cursor,
        int fetchLimit
    );
}
```

#### 注文詳細参照

`findCustomerOrder(...)` は、指定された `customerId` と `orderId` の両方に一致する注文の情報と OrderLine を取得し、`CustomerOrderView` として返す。

`findOperatorOrder(...)` は、対象注文の情報と OrderLine に加え、対象注文に関連する未解決の Inspection View を取得し、`OperatorOrderView` として返す。

いずれも対象注文が存在しない場合は `Optional.empty()` を返す。

実装には jOOQ を使用し、必要な属性を選択して Read Model に直接マッピングする。`Order` 集約の再構築は行わない。

注文に紐づく複数の OrderLine は、jOOQ の `MULTISET` を使用して取得し、`List<OrderLineView>` にマッピングする。

運用者向けでは、さらに対象注文に関連する未解決の Inspection View を `MULTISET` で取得し、`List<InspectionIssueView>` にマッピングする。

これにより、OrderLine と Inspection View がそれぞれ複数存在する場合でも、親となる注文1件に対して、それぞれのコレクションをネストした Read Model を構築する。

Inspection View は `orderId` が対象注文と一致し、かつ `resolved = false` のもののみを取得する。

`orderId` が null の Inspection View は、注文IDを指定する詳細参照では取得しない。

#### 注文一覧参照

`findCustomerOrders(...)` は、指定された `customerId` に紐づくすべての注文を取得し、`CustomerOrderSummaryView` として返す。

取得順序は `createdAt DESC, orderId DESC` とする。

`findIncompleteOrders(...)` は、`RECEIVED`、`AWAITING_INVENTORY_RESERVATION`、`AWAITING_PAYMENT_CONFIRMATION` の状態にある注文を取得し、`OperatorOrderSummaryView` として返す。

取得順序は `createdAt ASC, orderId ASC` とする。

いずれも一覧参照に必要な属性のみを取得し、OrderLine は取得しない。

`OperatorOrderSummaryView.hasUnresolvedIssue` は、対象注文に `resolved = false` の Inspection View が存在するかどうかを、SQL の `EXISTS` 条件によって取得する。

Inspection View の全件取得や、`Order` 集約の再構築は行わない。

#### カーソルによる取得位置の指定

一覧参照では、`OrderListCursor` により取得位置を指定する。

```text
OrderListCursor
  createdAt
  orderId
```

`cursor` が null の場合は、一覧の先頭から取得する。

顧客向け注文一覧では、カーソルに含まれる `createdAt` と `orderId` より小さいソートキーを持つレコードを取得する。

運用者向け注文一覧では、カーソルに含まれる `createdAt` と `orderId` より大きいソートキーを持つレコードを取得する。

`fetchLimit` は取得するレコード数の上限であり、Application Service からページサイズに1を加えた値が渡される。

Repository は取得したレコードを指定された順序で返す。

Application Service は取得件数から次ページの有無を判定し、返却する最後のレコードのソートキーから `nextCursor` を生成する。

`OrderQueryRepository` は読み取り専用とし、注文状態および Inspection View の更新は行わない。

---

### 6.3 OrderIdGenerator

`OrderIdGenerator` は注文IDを生成する。

```java
public interface OrderIdGenerator {
    OrderId generate();
}
```

`Order` 集約は `OrderId` の生成方法を知らない。

初期実装では UUID を利用する。

---

### 6.4 OutboxMessageIdGenerator

`OutboxMessageIdGenerator` は OutboxMessage ID を生成する。

```java
public interface OutboxMessageIdGenerator {
    String generate();
}
```

`OutboxMessageMapper` は、配送対象 DomainEvent を OutboxMessage に変換するときに `OutboxMessageIdGenerator` で message ID を生成する。

OutboxMessage は ID の生成方法を知らない。

初期実装では UUID を利用する。

---

### 6.5 OrderInspectionIdGenerator

`OrderInspectionIdGenerator` は Inspection View ID を生成する。

```java
public interface OrderInspectionIdGenerator {
    String generate();
}
```

`OrderInspectionView` は ID の生成方法を知らない。

初期実装では UUID を利用する。

---

### 6.6 OutboxProcessingTokenGenerator

`OutboxProcessingTokenGenerator` は、OutboxMessage の処理試行を識別する token を生成する。

```java
public interface OutboxProcessingTokenGenerator {
    String generate();
}
```

OutboxMessage は token の生成方法を知らない。

初期実装では UUID を利用する。

---

### 6.7 OutboxMessageRepository

`OutboxMessageRepository` は、OutboxMessage の取得および永続化を担う Application Port である。

```java
public interface OutboxMessageRepository {
    void saveAll(List<OutboxMessage> messages);

    List<OutboxMessage> findPendingMessages(int limit);

    List<OutboxMessage> findStaleProcessingMessages(
        Instant threshold,
        int limit
    );

    void save(OutboxMessage message);

    boolean saveIfProcessingTokenMatches(
        OutboxMessage message,
        String expectedProcessingToken
    );
}
```

OutboxMessage は、配送対象 DomainEvent を RabbitMQ に publish するために保存するメッセージ配送予定情報である。

`saveIfProcessingTokenMatches(...)` は、publish 結果を保存しようとしている処理が、現在 DB 上で `PROCESSING` として管理されている処理と同じであることを `processingToken` で確認するために使う。

---

### 6.8 ProcessedMessageRepository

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

---

### 6.9 OrderInspectionRepository

`OrderInspectionRepository` は、Inspection View の保存、同一 issue の重複確認、および解消確認対象となる `STUCK_ORDER` の検索を担う。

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

これは、非同期処理中に検出した問題・停滞を Inspection View として記録し、STUCK_ORDER がすでに解消しているかを確認し、解消済みへ更新するための Repository である。

`findResolvableStuckOrders(...)` は、現在の注文状態が検出時の状態から変化している未解決 `STUCK_ORDER` を、検出時刻の古いものから最大 `limit` 件取得する。

取得した `STUCK_ORDER` は、`StuckOrderResolutionProcessor` が現在の Order 状態を確認し、解消済みとして更新する。

複数の Detector が並行実行された場合でも、同じ `STUCK_ORDER` を同時に処理しないよう永続化実装側で排他制御する。

---

### 6.10 OrderInspectionQueryRepository

`OrderInspectionQueryRepository` は、運用者向けの未解決Inspection一覧参照に必要な情報を取得する。

`OrderInspectionRepository` が Inspection View の保存、重複確認、および解消処理に必要な検索を担うのに対し、`OrderInspectionQueryRepository` は一覧表示に必要な属性のみを取得し、Read Model にマッピングする。

```java
public interface OrderInspectionQueryRepository {
    List<InspectionIssueSummaryView> findUnresolvedIssues(
        InspectionListCursor cursor,
        int fetchLimit
    );
}
```

`findUnresolvedIssues(...)` は、`resolved = false` の Inspection View を取得し、`InspectionIssueSummaryView` として返す。

注文IDによる絞り込みは行わず、`orderId` が null のレコードも取得する。

`orderStatus` は `order_inspection_views.order_status` から取得し、注文の現在状態を取得するためのJOINは行わない。

実装には jOOQ を使用し、必要な属性のみを Read Model に直接マッピングする。`OrderInspectionView` の再構築は行わない。

取得順序は以下とする。

```text
detectedAt ASC
id ASC
```

一覧参照では、`InspectionListCursor` により取得位置を指定する。

```text
InspectionListCursor
  detectedAt
  id
```

`cursor` が null の場合は、一覧の先頭から取得する。

カーソルが指定された場合は、`detectedAt` と `id` の組み合わせがカーソルのソートキーより大きいレコードを取得する。

`fetchLimit` は取得するレコード数の上限であり、Application Service からページサイズに1を加えた値が渡される。

Repository は取得したレコードを指定された順序で返す。

Application Service は取得件数から次ページの有無を判定し、返却する最後のレコードのソートキーから `nextCursor` を生成する。

`OrderInspectionQueryRepository` は読み取り専用とし、Inspection View の記録内容および解消状態を変更しない。

---

### 6.11 Stuck order candidate search

`OrderRepository` は、`StuckOrderDetector` が滞留候補を batch 取得するための最小限の検索 Port を持つ。

```java
List<Order> findStuckOrderCandidates(
    Collection<OrderStatus> statuses,
    Instant cutoff,
    int limit
);
```

検索対象は、指定された status にあり、現在の状態へ遷移してから cutoff より長く経過している注文とする。

ただし、現在の status に対する未解決の `STUCK_ORDER` がすでに記録されている注文は、重複記録を避けるため検索対象から除外する。

候補は滞留時間の長いものから最大 `limit` 件取得する。

取得した候補は `StuckOrderDetectionProcessor` が確認し、`STUCK_ORDER` として Inspection View に記録する。

複数の Detector が並行実行された場合でも、同じ候補を同時に処理しないよう永続化実装側で排他制御する。

対象となる status は Application 層で管理し、検索 Port に渡す。

```text
AWAITING_INVENTORY_RESERVATION
AWAITING_PAYMENT_CONFIRMATION
```

---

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

Order の永続化と OutboxMessage の保存は同一データベース上で行い、Application Service の同一トランザクションで更新する。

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

`processingToken` は、古い配送処理の結果によって新しい処理状態が上書きされることを防ぐために利用する。

RabbitMQ に publish 成功後、`PUBLISHED` に更新し、`processingStartedAt` と `processingToken` を `null` に戻す。

この状態更新は、処理開始時に取得した `processingToken` と DB 上の `processingToken` が一致する場合だけ成功する。

publish 失敗時は publish 失敗として記録する。

再試行可能な publish 失敗では `PENDING` に戻し、`processingStartedAt` と `processingToken` を `null` に戻して、次回以降の scheduled 実行で再試行できるようにする。

`publishFailureCount` が上限に達した場合、`FAILED` に更新し、`processingStartedAt` と `processingToken` を `null` に戻した上で Inspection View に `OUTBOX_PUBLISH_FAILED` として記録する。

### 7.1 OutboxMessage に変換する DomainEvent

DomainEvent のすべてを OutboxMessage に変換するわけではない。

OutboxMessage に変換するのは、外部 Simulator へ配送する必要がある DomainEvent のみである。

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

ただし、外部 Simulator へさらに配送する必要はない。

次に外部配送すべきイベントは `PaymentConfirmationRequired` である。

---

## 8. OutboxPublisher

`OutboxPublisher` は、OutboxMessage の配送を進めるために、以下の Processor を順に呼び出す orchestration component である。

- `StaleOutboxMessageRecoveryProcessor`  
  一定時間 `PROCESSING` のままになっている OutboxMessage を `PENDING` に戻し、再び配送可能な状態にする
- `OutboxMessageProcessingStartProcessor`  
    `PENDING` の OutboxMessage を取得し、`processingToken` を設定して `PROCESSING` に更新する
- `OutboxMessagePublishProcessor`  
    `PROCESSING` の OutboxMessage を RabbitMQ へ配送し、その結果を保存する

`OutboxPublisher` 自身は OutboxMessage の状態更新や RabbitMQ への publish を直接行わず、それぞれを担当する Processor を呼び出す。

RabbitMQ への publish は `OutboxMessagePublishProcessor` から `OutboxMessagePublisher` Port を介して行う。

Infrastructure 層では、`RabbitMqOutboxMessagePublisher` が `OutboxMessagePublisher` を実装し、RabbitMQ への実際の publish を行う。

初期実装では、Spring の `@Scheduled` による polling 型 publisher とする。

`@Scheduled` は `OutboxPublisherScheduler` に付与し、`OutboxPublisher` 自体にはトランザクション境界を置かない。

OutboxMessage の再配送可能化、`PENDING` から `PROCESSING` への状態更新、および publish 結果の保存は、それぞれを担当する Processor が独立したトランザクションで実行する。

```text
OutboxPublisherScheduler
  -> OutboxPublisher を定期実行

OutboxPublisher
  -> StaleOutboxMessageRecoveryProcessor
     -> 一定時間 PROCESSING のままになっている OutboxMessage を取得
     -> processingStartedAt と processingToken を null に戻す
     -> PENDING に戻す
     -> 保存する

  -> OutboxMessageProcessingStartProcessor
     -> 処理開始可能な PENDING の OutboxMessage を取得
     -> processingToken を発行する
     -> PROCESSING に更新する
     -> 保存する

  -> OutboxMessagePublishProcessor
     -> OutboxMessagePublisher を介して RabbitMQ に publish
     -> 成功したら processingToken が一致する場合だけ PUBLISHED に更新
     -> 再試行可能な失敗なら processingToken が一致する場合だけ publishFailureCount / lastError を更新して PENDING に戻す
     -> publishFailureCount が上限に達したら processingToken が一致する場合だけ FAILED に更新
     -> FAILED の保存に成功した場合だけ OUTBOX_PUBLISH_FAILED として Inspection View に記録

OutboxMessagePublisher
  -> Infrastructure 実装が RabbitMQ への publish を実行
```

publish に失敗した OutboxMessage は、再試行上限に達するまで、次回以降の scheduled 実行で再試行する。

`PROCESSING` のまま一定時間が経過した OutboxMessage は、処理が途中で停止した可能性があるものとして `PENDING` に戻し、再び配送対象とする。

これにより、RabbitMQ への publish には成功したものの、`PUBLISHED` への状態更新前に process が停止した場合でも、後続の scheduled 実行で再配送できる。

このため、メッセージ配送は at-least-once となり、同じ message が複数回配送される可能性がある。

重複配送は consumer 側の冪等性によって扱う。

一方、`PROCESSING` の OutboxMessage を `PENDING` に戻して再処理した場合、以前の配送処理が遅れて完了し、その結果によって新しい処理の状態を上書きする可能性がある。

これを防ぐため、OutboxMessage の処理開始ごとに `processingToken` を発行する。

`OutboxMessagePublishProcessor` は処理開始時の `processingToken` を保持し、publish 結果を保存するときに `OutboxMessageRepository.saveIfProcessingTokenMatches(...)` を使用する。

DB 上の `processingToken` が処理開始時の token と一致する場合だけ、`PUBLISHED`、`PENDING`、または `FAILED` への状態更新を保存する。

token が一致しない場合は、その配送処理より後に別の処理が開始されているものとして、古い処理結果による状態更新を行わない。

再試行上限に達した OutboxMessage は `FAILED` として記録し、Inspection View では運用者確認対象として扱う。

`OutboxPublisher` は `Order` 集約の状態を変更しない。

本プロジェクトでは、Outbox pattern により Order の更新とメッセージ配送予定の保存を同一トランザクションで行うとともに、配送が継続できなくなった場合はその情報を運用者が確認できるようにする。

Infrastructure 層では、複数の OutboxPublisher が並行して動作する場合でも同じ OutboxMessage を同時に処理しないよう、処理対象の取得に PostgreSQL の `FOR UPDATE SKIP LOCKED` を使用する。

この排他制御は Infrastructure 層で実現し、Application 層の Port や Processor には PostgreSQL 固有の仕組みを露出させない。

RabbitMQ への publish 中は、処理対象を取得した際の行ロックを保持しない。

---

## 9. RabbitMQ 連携

RabbitMQ は、境界間の非同期メッセージ配送に利用する message broker である。

RabbitMQ では、producer が message を exchange に publish する。

exchange は routing key と binding に基づいて、message を queue に配送する。

consumer は queue を購読し、RabbitMQ は購読中の consumer に message を配送する。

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

RabbitMQ と Ordering Context の Application 層の間は `RabbitMQ Listener` と Result Handler が接続する。

RabbitMQ Listener は consumer として queue を購読し、受信した message を command / DTO に変換して Result Handler を呼び出す。

外部 result message の場合、Result Handler は `OptimisticLockRetryExecutor` 経由で Application Service を実行する。

RabbitMQ は、Ordering Context から外部 Simulator への message 配送と、外部 Simulator から Ordering Context への result message 配送の両方に利用する。

Ordering Context から外部 Simulator への配送:

```text
OutboxMessage
  -> OutboxPublisher
  -> RabbitMQ Exchange
  -> RabbitMQ Queue
  -> Simulator Listener
  -> Simulator
```

外部 Simulator から Ordering Context への結果通知:

```text
Simulator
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

初期実装では、ここで宣言する exchange と queue は、RabbitMQ の再起動後も定義が保持される設定とする。

Ordering Context は publisher として、`ordering.events` を宣言する。

Inventory Simulator は、Ordering Context からの商品確保要求を受信する consumer である。

- `inventory.inventory-reservation-required.queue` を宣言する
- この queue を `ordering.events` の `inventory.reservation.required` に binding する
- `ordering.events` は Ordering Context が所有するため、Inventory Simulator では宣言しない

また、Inventory Simulator は商品確保結果の publisher として `inventory.events` を宣言する。

Payment Simulator は、Ordering Context からの支払い確認要求を受信する consumer である。

- `payment.payment-confirmation-required.queue` を宣言する
- この queue を `ordering.events` の `payment.confirmation.required` に binding する
- `ordering.events` は Ordering Context が所有するため、Payment Simulator では宣言しない

また、Payment Simulator は支払い確認結果の publisher として `payment.events` を宣言する。

Notification Simulator は、注文成立・取消イベントを受信する consumer である。

- `notification.order-events.queue` を宣言する
- この queue を `ordering.events` の `order.confirmed` と `order.cancelled` に binding する
- `ordering.events` は Ordering Context が所有するため、Notification Simulator では宣言しない

Notification Simulator は初期実装では publisher ではないため、Notification が所有する exchange は持たない。

Ordering Context は、Inventory Simulator と Payment Simulator から結果を受信する consumer として、次の queue と binding を宣言する。

- `ordering.inventory-reservation-results.queue` を `inventory.events` の `inventory.reservation.succeeded` / `inventory.reservation.failed` に binding する
- `ordering.payment-confirmation-results.queue` を `payment.events` の `payment.confirmation.succeeded` / `payment.confirmation.failed` に binding する

`inventory.events` は Inventory Simulator が publisher として所有し、`payment.events` は Payment Simulator が publisher として所有する。

そのため、Ordering Context は consumer としてこれらの exchange を参照するが、exchange 自体は宣言しない。

Topology の定義値は各 module の境界内に持つ。

同じ exchange 名や routing key が publisher 側と consumer 側の双方に必要な場合でも、別 module の Java 定義クラスを共有しない。

例えば `inventory.reservation.succeeded` は、Inventory 側では publish contract として定義し、Ordering 側では consume contract として独立して定義する。

---

## 10. RabbitMQ Listener

RabbitMQ Listener は、queue から message を受信し、対応する Handler または Application Service を呼び出す。

外部 result message の場合、Listener は Application Service を直接呼び出さず、Result Handler を呼び出す。

Listener の責務は薄く保つ。

Listener が行うことは以下である。

- RabbitMQ message を受信する
- message payload を Application Service 用の command / message object に変換する
- 外部 result message の場合は Result Handler を呼び出す
- Simulator が受信する message の場合は、対応する Simulator component を呼び出す

Listener が行わないことは以下である。

- `Order` 集約を直接操作しない
- トランザクション境界を持たない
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

`InventoryReservationFailed` は商品を必要数量分確保できなかったという業務結果にのみ使用する。

Inventory Simulator 側で一時的な技術障害が発生し、商品確保処理を完了できなかった場合は、inventory.reservation.failed として結果を返さない。

必須項目の欠落や payload の形式不正などにより業務処理できない場合でも、`messageId` を取得できる message は `INVALID_MESSAGE` として Inspection View に記録する。

また、同じ message の再処理を避けるため、`ProcessedMessage` も保存する。

`messageId` を取得できない場合は、同じ message を識別して重複記録や再処理を防げない。

そのため、初期実装では Inspection View や `ProcessedMessage` には保存せず、message を破棄する。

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

`PaymentConfirmationFailed` では、Ordering Context は支払い確認失敗の詳細理由を利用しない。

支払い確認失敗という事実を `PAYMENT_FAILED` として注文取消に反映するため、result payload に `failureReason` が含まれていても application command には持ち込まない。

そのため、`failureReason` が欠落または blank であっても `INVALID_MESSAGE` とはしない。

`PaymentConfirmationFailed` は、注文成立に必要な支払い上の条件が満たされなかったという業務結果にのみ使用する。

Payment Simulator 側で一時的な技術障害が発生し、支払い確認処理を完了できなかった場合は、`payment.confirmation.failed` として結果を返さない。

必須項目の欠落や payload の形式不正などにより業務処理できない場合でも、`messageId` を取得できる message は `INVALID_MESSAGE` として Inspection View に記録する。

また、同じ message の再処理を避けるため、`ProcessedMessage` も保存する。

`messageId` を取得できない場合は、同じ message を識別して重複記録や再処理を防げない。

そのため、初期実装では Inspection View や `ProcessedMessage` には保存せず、message を破棄する。

---

## 11. Inbox pattern / ProcessedMessage

本プロジェクトでは、受信側の冪等性を確保するために、Inbox pattern の考え方に基づく処理済み記録を利用する。

ただし、初期実装では受信した message 本体を永続化して処理状態を管理する Inbox は実装しない。

受信メッセージの処理済み記録として `processed_messages` のみを保存する。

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

---

## 12. トランザクション境界

### 12.1 注文作成

注文作成では、以下を同一トランザクションで行う。

```text
Order 保存
OutboxMessage 保存
```

処理順序は以下である。

```text
Order.create(...)
order.requestInventoryReservation(...)
OrderRepository.save(order)
OutboxMessageRepository.saveAll(deliverableEvents)
commit
```

RabbitMQ への publish は、このトランザクション内では行わない。

---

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

---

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

---

### 12.4 注文状況参照

顧客向け・運用者向けの注文状況参照およびInspection一覧参照は、注文状態やInspection Viewを変更しない読み取り処理である。

注文詳細参照では、対象注文の情報を取得し、顧客向けまたは運用者向けの Read Model として返す。

顧客向け注文一覧では、指定された顧客に紐づく注文を取得する。

運用者向け注文一覧では、処理が完了していない注文を取得する。

運用者向けInspection一覧では、注文との関連付けの有無にかかわらず、未解決として記録されているInspection Viewを取得する。

これらの読み取り処理では、`Order` 集約や `OrderInspectionView` を更新対象として再構築せず、Query Repositoryから必要な属性のみを取得する。

また、OutboxMessage や ProcessedMessage は作成しない。

---

### 12.5 楽観ロック競合

同一 `Order` に対する複数の result message が並行して処理される可能性がある。

楽観ロック競合の retry は、Application Service の外側に置く `OptimisticLockRetryExecutor` で制御する。

RabbitMQ Listener は result message ごとの Handler を呼び出し、Handler は `OptimisticLockRetryExecutor` 経由で Application Service を実行する。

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

最大試行回数を超えても楽観ロック競合が解消しない場合の扱いは、`5.6 OptimisticLockRetryExecutor` に記載する。

---

### 12.6 Invalid message

message として処理できない場合は、`INVALID_MESSAGE` として Inspection View に記録する。

例:

- 必須項目が欠落している
- message type が未知である
- payload の形式が不正である
- 対象 orderId が存在しない
- 値オブジェクトを生成できない値が含まれている

`messageId` と `consumerName` を取得できる場合は、同一 message の再処理を避けるために `ProcessedMessage` も保存する。

```text
Invalid message 受信
  -> OrderInspectionView 保存
  -> ProcessedMessage 保存
  -> commit
```

`messageId` 自体を取得できないほど payload が壊れている場合は、`processed_messages` による重複判定はできない。

この場合、Inspection View に記録するために必要な識別情報も不足するため、初期実装では永続的な issue 記録の対象外とする。

同じ message が例外発生後に即座に再配送され続けることを避けるため、RabbitMQ Listener の処理で例外が発生した場合は、その message を requeue しない設定とする。

初期実装では、このケース専用の dead-letter exchange / dead-letter queue は設定しない。

そのため、識別情報を取得できない invalid message は、初期実装では破棄される。

---

### 12.7 Outbox publish

OutboxPublisher の処理は、注文作成や外部結果反映とは別のトランザクションで実行する。

また、OutboxPublisher 自体はトランザクション境界を持たず、それぞれの Processor が独立したトランザクションで処理を行う。

```text
TX1 StaleOutboxMessageRecoveryProcessor
  一定時間 PROCESSING のままになっている OutboxMessage を取得
  processingStartedAt / processingToken を null に戻す
  PENDING に戻す
  保存する

TX2 OutboxMessageProcessingStartProcessor
  処理開始可能な PENDING の OutboxMessage を取得
  processingToken を発行する
  PROCESSING に更新する
  保存する

TX3.. OutboxMessagePublishProcessor
  PROCESSING の OutboxMessage を1件ずつ RabbitMQ に publish
  processingToken が一致する場合だけ publish 結果を保存する
  成功時は PUBLISHED に更新する
  再試行可能な失敗時は PENDING に戻す
  再試行上限に達した場合は FAILED に更新する
```

RabbitMQ への publish は `OutboxMessagePublishProcessor` の処理中に行うが、処理対象を取得した際の行ロックは publish 中には保持しない。

publish 失敗時は、`publishFailureCount` を増加させ、`lastError` に失敗内容を記録する。

再試行上限に達していない場合は `PENDING` に戻し、`processingStartedAt` と `processingToken` を `null` に戻す。

`publishFailureCount` が再試行上限に達した場合は、OutboxMessage の `FAILED` への更新と Inspection View への記録を同一トランザクションで行う。

```text
OutboxMessage を FAILED に更新
processingStartedAt を null に戻す
processingToken を null に戻す
OrderInspectionView を OUTBOX_PUBLISH_FAILED として保存
commit
```

---

### 12.8 Stuck order の検出

`StuckOrderDetector` は orchestration のみを担当し、トランザクション境界を持たない。

既存の `STUCK_ORDER` がすでに解消していることの確認と、新たな `STUCK_ORDER` の検出は、それぞれ別の Processor が独立したトランザクションで実行する。

各 Processor は、候補検索に `FOR UPDATE SKIP LOCKED` を使用し、取得した行のロックを同じトランザクション内の保存処理が完了するまで保持する。

既存の `STUCK_ORDER` の確認では `order_inspection_views` の候補行を、新規検出では `orders` の候補行をロックする。

複数の Detector が並行実行された場合は、他のトランザクションがロックしている候補をスキップし、別の候補を処理する。

```text
StuckOrderDetector.detect()
  -> StuckOrderResolutionProcessor.resolveResolvableStuckOrders()
     -> 現在の Order 状態が検出時から変化している未解決 STUCK_ORDER を取得
     -> resolved = true と resolvedAt を保存

  -> StuckOrderDetectionProcessor.recordNewStuckOrders()
     -> 一定時間以上、中間状態に留まっている Order を取得
     -> 現在の status に対する未解決 STUCK_ORDER が存在しないことを確認
     -> OrderInspectionView を保存
```

`StuckOrderDetector` は `Order` の状態を変更しない。

`STUCK_ORDER` は Order 状態の正本ではなく、運用者向け Inspection View に記録する問題・停滞情報である。

Order の状態更新時に、対応する `STUCK_ORDER` を同期的に解消済みへ更新する処理は行わない。

そのため、Detector と Order 更新が並行した場合、一時的に現在の Order 状態と一致しない未解決 `STUCK_ORDER` が残ることを許容する。

後続の Detector 実行時に現在の Order 状態を確認し、すでに停滞状態ではなくなっている `STUCK_ORDER` を解消済みへ更新する。

---

## 13. 外部結果の重複・矛盾・不正

### 13.1 重複メッセージ

同一の `(messageId, consumerName)` が `processed_messages` に存在する場合、重複メッセージとして扱う。

この場合、注文状態は変更しない。

重複メッセージは、通常は Inspection View に運用上の問題として記録しない。

RabbitMQ などの message broker では、同じ message が再配送される可能性があるためである。

受信側では、再配送された同じ message を安全に処理せず終了できるようにすることで冪等性を確保する。

そのため、重複メッセージ自体は運用者の確認対象とはしない。

---

### 13.2 状態に合わない結果

`Order` 集約は、現在の状態で受け入れ可能な結果のみを反映する。

例えば、以下の結果は受け入れない。

- 取消済み注文に対する商品確保成功
- 取消済み注文に対する支払い確認成功
- 成立済み注文に対する支払い確認失敗

このように現在の `Order` 状態と整合しない結果を受け取った場合、`Order` 集約は `DomainException` を発生させる。

Application Service はこれを単なるシステムエラーとは扱わず、外部から受信した結果と現在の `Order` 状態が矛盾しているものとして、Inspection View に `CONFLICTING_MESSAGE` を記録する。

この場合、`Order` の状態は変更しない。

---

### 13.3 処理できないメッセージ

必須項目の欠落や payload の形式不正などにより、業務処理に利用できない message は `INVALID_MESSAGE` として扱う。

例えば、以下のような場合が該当する。

- 必須項目が欠落している
- message type が未知である
- payload の形式が不正である
- 対象の orderId が存在しない
- 値オブジェクトを生成できない値が含まれている

このような message を受信した場合、注文状態には反映せず、Inspection View に `INVALID_MESSAGE` を記録する。

`CONFLICTING_MESSAGE` との違いは以下である。

```text
CONFLICTING_MESSAGE
  message 自体は業務処理に利用できる
  ただし、現在の Order 状態と結果が矛盾している

INVALID_MESSAGE
  message の形式、必須項目、参照先などに問題があり
  業務処理に利用できない
```

---

### 13.4 楽観ロック競合

楽観ロック競合は、同一 `Order` に対する一時的な並行更新競合である。

これは、受信 result message が業務的に矛盾していることを意味しない。

そのため、楽観ロック競合が発生した場合は Application Service を再実行し、最新の `Order` 状態で result message を再度処理する。

最新の `Order` 状態でも result message を受け入れられない場合に、初めて `CONFLICTING_MESSAGE` として扱う。

```text
楽観ロック競合
  -> 同一 Order に対する一時的な並行更新競合
  -> retry して最新の Order 状態で再処理する
  -> それ自体は Inspection View に記録しない

CONFLICTING_MESSAGE
  -> 最新の Order 状態でも result message を受け入れられない
  -> Order の状態は変更しない
  -> Inspection View に CONFLICTING_MESSAGE を記録する
```

楽観ロック競合時の retry 制御、および最大試行回数超過時の扱いは、`5.6 OptimisticLockRetryExecutor` に記載する。

---

### 13.5 Stuck order

`STUCK_ORDER` は、一定時間以上、中間状態に留まっている注文を表す。

対象となる代表的な状態は以下である。

```text
AWAITING_INVENTORY_RESERVATION
AWAITING_PAYMENT_CONFIRMATION
```

`STUCK_ORDER` は、受信 message の矛盾や不正を表すものではない。

非同期処理のどこかで後続処理が進んでいない可能性を示す、運用上の検出結果である。

原因としては、要求 message の配送失敗、Simulator 側の処理停止、result message の配送失敗や処理失敗などが考えられる。

`STUCK_ORDER` は `Order` 集約の状態を変更しない。

運用者確認対象として Inspection View に記録する。

具体的な検出条件、threshold、処理フローは `16. StuckOrderDetector` に記載する。

---

## 14. 後続処理への接続

`OrderConfirmed` と `OrderCancelled` は、Ordering Context で発生した業務上の事実である。

本プロジェクトでは、これらを Notification Simulator への連携に利用する。

支払い確認失敗によって注文を取り消した場合、業務上は確保済み商品の解放が必要である。

ただし、本プロジェクトでは Inventory Simulator が在庫予約状態を保持しないため、商品解放処理は実装しない。

### 14.1 注文成立後

`OrderConfirmed` が発生した場合、Outbox を経由して RabbitMQ に publish し、Notification Simulator が購読して顧客への連絡をシミュレートする。

```text
OrderConfirmed
  -> OutboxMessage
  -> OutboxPublisher
  -> exchange: ordering.events
     routing key: order.confirmed
  -> queue: notification.order-events.queue
  -> Notification Simulator
```

顧客への連絡成功・失敗は、`Order` 集約の状態を変更しない。

Notification Simulator は `messageId`、`orderId`、`customerId` を受け取り、INFOログに顧客への連絡のシミュレーション結果を出力する。

初期実装では常に成功扱いとし、実際の email、SMS、push notification などの外部通知サービスには接続しない。

DBへの永続化、Inbox、Outbox、重複排除は行わないため、RabbitMQ の at-least-once delivery により再配送された message は再度ログを出力する。

初期実装では、通知成功・通知失敗を表す result message は publish しない。

---

### 14.2 注文取消後

`OrderCancelled` が発生した場合、Outbox を経由して RabbitMQ に publish し、Notification Simulator が購読して顧客への連絡をシミュレートする。

```text
OrderCancelled
  -> OutboxMessage
  -> OutboxPublisher
  -> exchange: ordering.events
     routing key: order.cancelled
  -> queue: notification.order-events.queue
  -> Notification Simulator
```

Notification Simulator は `messageId`、`orderId`、`customerId` を受け取り、INFOログに顧客への取消連絡のシミュレーション結果を出力する。

初期実装では常に成功扱いとし、実際の email、SMS、push notification などの外部通知サービスには接続しない。

DBへの永続化、Inbox、Outbox、重複排除は行わないため、RabbitMQ の at-least-once delivery により再配送された message は再度ログを出力する。

初期実装では、通知成功・通知失敗を表す result message は publish しない。

支払い確認失敗による注文取消の場合、業務上は確保済み商品の解放が必要である。

ただし、Inventory Simulator は在庫予約状態を保持しないため、本プロジェクトでは商品解放を実装しない。

---

### 14.3 後続処理結果の扱い

本プロジェクトでは、Notification Simulator から Ordering Context へ顧客への連絡結果を返さない。

また、Inventory Simulator では商品解放自体を実装しないため、商品解放結果も存在しない。

したがって、初期実装ではこれらの後続処理結果を Inspection View に記録する仕組みも持たない。

---

## 15. 注文状況参照と Inspection View

本プロジェクトでは、注文の現在状態を参照する処理と、非同期処理中に発生した問題・停滞を参照する処理を区別する。

注文状態の正本は `Order` 集約である。

Inspection View は、正常な注文を含むすべての注文状態を複製するための Query Model ではない。

Inspection View には、運用上確認すべき問題または停滞を記録する。

### 15.1 顧客向け注文状況確認

顧客向け注文状況確認では、対象注文の現在状態を確認できるようにする。

顧客は、自分の注文が以下のどの状態にあるかを確認できる。

```text
RECEIVED
AWAITING_INVENTORY_RESERVATION
AWAITING_PAYMENT_CONFIRMATION
CONFIRMED
CANCELLED
```

これらの `OrderStatus` によって、注文が成立済み、取消済み、処理途中のどれにあるか、および処理途中の場合は現在どの段階にあるかを表現する。

注文IDを指定した詳細参照では、対象注文の現在状態と注文内容を提供する。

注文一覧参照では、指定された顧客に紐づくすべての注文を対象とし、注文の作成日時が新しいものから順に提供する。

顧客向け参照では、Inspection View に記録された運用上の問題・停滞情報は提供しない。

---

### 15.2 運用者向け注文状況確認

運用者向け注文状況確認では、注文の現在状態に加え、必要に応じて問題・停滞情報を確認できるようにする。

注文IDを指定した詳細参照では、成立済み、取消済み、処理途中を含む対象注文の現在状態と、関連する未解決のInspection Viewを提供する。

一方、注文一覧参照では、処理が完了していない注文を対象とし、作成日時が古いものから順に提供する。

一覧には、対象注文に未解決のInspection Viewが存在するかを示す情報も含める。

また、Inspection View の一覧も参照できるようにする。これにより、特定の注文に紐づかない問題も確認できる。

---

### 15.3 Inspection View

Inspection View は、非同期処理における失敗、矛盾、停滞を `Order` 集約に混ぜず、運用者向けに参照できるようにするためのモデルである。

Inspection View は、`orders` の状態を同期するための非同期 projection ではない。

Command 処理、OutboxPublisher、StuckOrderDetector などが検出した問題を、検出した処理のトランザクション内で保存する。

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

---

### 15.4 issue_type

Inspection View では、運用者が確認すべき問題を `issueType` として分類する。

初期実装で扱う issue type は以下である。

```text
OUTBOX_PUBLISH_FAILED
CONFLICTING_MESSAGE
INVALID_MESSAGE
STUCK_ORDER
```

`OUTBOX_PUBLISH_FAILED` は、OutboxMessage の RabbitMQ publish が規定回数失敗し、配送処理を継続できなくなったことを表す。

`CONFLICTING_MESSAGE` は、message としては正しいが、現在の Order 状態と矛盾する外部結果を表す。

`INVALID_MESSAGE` は、message として業務処理に利用できない入力を表す。

`STUCK_ORDER` は、一定時間以上中間状態に留まっている注文を表す。

---

### 15.5 issue_type ごとの更新契機

`OUTBOX_PUBLISH_FAILED` は、OutboxMessagePublishProcessor が OutboxMessage の publish 失敗回数上限に達したときに記録する。

```text
outbox_messages.status = FAILED
  -> order_inspection_views.issue_type = OUTBOX_PUBLISH_FAILED
```

`CONFLICTING_MESSAGE` は、外部 result message の形式は正しいが、現在の Order 状態と矛盾している場合に記録する。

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

---

### 15.6 suggested_action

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
```

初期実装では、`suggestedAction` は固定文言で設定する。

---

## 16. StuckOrderDetector

`StuckOrderDetector` は、一定時間以上、中間状態に留まっている注文を検出する application component である。

非同期処理では、RabbitMQ 経由の message 配送、Simulator、Listener などのどこかで後続処理が進まず、注文が中間状態のまま残る可能性がある。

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

複数の Detector が並行実行された場合は、PostgreSQL の `FOR UPDATE SKIP LOCKED` により、同じ候補を同時に処理しないようにする。

新たな stuck order の検出では `orders` の候補行を、既存の `STUCK_ORDER` の解消確認では `order_inspection_views` の候補行を対象とする。

ロック中の行は batch size に数えず、ロックされていない候補を最大 batch size 件取得する。

取得順は、新たな検出では `status_changed_at` の古い順、既存の `STUCK_ORDER` の解消確認では `detected_at` の古い順とする。

行ロックは各 Processor のトランザクション内に閉じ、既存の `STUCK_ORDER` の解消確認と新たな stuck order の検出は別トランザクションで実行する。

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
     -> 現在の Order 状態が検出時から変化している未解決の STUCK_ORDER を取得
     -> resolved = true と resolved_at を保存

  -> StuckOrderDetectionProcessor
     -> 一定時間以上、中間状態に留まっている Order を取得
     -> 現在の status に対する未解決の STUCK_ORDER が存在しないことを確認
     -> OrderInspectionView を作成
     -> order_inspection_views に保存
```

`StuckOrderDetector` は、`Order` 集約の状態を変更しない。

検出した `STUCK_ORDER` は、運用者向けの Inspection View に記録する。

同じ注文の現在の status に対する未解決の `STUCK_ORDER` がすでに存在する場合は、重複して記録しない。

`STUCK_ORDER` の記録と解消済みへの更新は、結果整合性で扱う。

`Order` の状態が更新された際に、対応する `STUCK_ORDER` を同時に解消済みへ更新する処理は行わない。

そのため、`Order` の状態が進んだ後も未解決の `STUCK_ORDER` が一時的に残る場合があるが、後続の `StuckOrderDetector` 実行時に現在の `Order` 状態を確認し、`resolved = true` と `resolved_at` を保存する。

stuck order を検出するため、`Order` が現在の status に遷移した時刻を `status_changed_at` として保存する。

`status_changed_at` の保存方法やDB上の定義は、`docs/database-design.md` に記載する。

---

## 17. Simulator module

本プロジェクトでは、Inventory、Payment、Notification を独立してデプロイするサービスとしては実装しない。

これらは、Ordering Context の外部依存をシミュレートするためのシミュレータとして、同一の Spring Boot アプリケーション内に配置する。

Ordering Context は、各シミュレータの具体的な処理を直接呼び出さない。

コンテキスト間の連携は、RabbitMQ の message を通じて行う。

### 17.1 Inventory Simulator

Inventory Simulator は、`InventoryReservationRequired` を受信し、商品確保成功または商品確保失敗を表す result message を publish する。

`InventoryReservationRequired` の message には、注文に含まれる商品IDと数量を含める。

ただし、初期実装では実際の在庫数を管理しない。

商品を確保できるかどうかの判定には、`inventory.simulator.unavailable-product-ids` の設定値を使用する。

注文に含まれる商品のうち1件でも設定値に含まれている場合は `inventory.reservation.failed`、1件も含まれていない場合は `inventory.reservation.succeeded` へ publish する。

そのため、初期実装では数量と実際の在庫数を比較して商品を確保できるか判定する処理は行わない。

result message の `messageId` は、受信した `InventoryReservationRequired` の `messageId` から次の形式で生成する。

```text
inventory-reservation-result:<requestMessageId>
```

同じ `InventoryReservationRequired` が再配送された場合は、同じ `messageId` を持つ結果メッセージを再度 publish する。

Inventory Simulator では、DBへの永続化、Inbox、Outbox、重複排除を行わない。

在庫の予約状態も保持しないため、確保済み商品の解放は実装しない。

---

### 17.2 Payment Simulator

Payment Simulator は、`PaymentConfirmationRequired` を受信し、支払い確認成功または支払い確認失敗を表す result message を publish する。

`PaymentConfirmationRequired` には、以下の情報を含める。

```text
messageId
orderId
customerId
paymentMethodId
```

`paymentMethodId` は、Ordering Context で注文に対して選択された支払い方法を識別する値である。

Payment Simulator はこの値を受け取るが、初期実装では実際の支払い処理を行わない。

支払い確認の成否判定には、`payment.simulator.failed-customer-ids` の設定値を使用する。

`customerId` が設定値に含まれている場合は `payment.confirmation.failed`、含まれていない場合は `payment.confirmation.succeeded` へ publish する。

そのため、`paymentMethodId` はコンテキスト間の契約として受け渡すが、初期実装の成否判定には利用しない。

結果メッセージの `messageId` は、受信した `PaymentConfirmationRequired` の `messageId` から次の形式で生成する。

```text
payment-confirmation-result:<requestMessageId>
```

同じ `PaymentConfirmationRequired` が再配送された場合は、同じ `messageId` を持つ結果メッセージを再度 publish する。

Payment Simulator では、DBへの永続化、Inbox、Outbox、重複排除を行わない。

---

### 17.3 Notification Simulator

Notification Simulator は、`OrderConfirmed` または `OrderCancelled` を受信し、顧客への連絡をシミュレートする。

```text
OrderConfirmed
OrderCancelled
  -> Notification Simulator
```

初期実装では、Notification Simulator は成功扱いで処理し、INFOログを出力する。

実際の email、SMS、push notification などの外部通知サービスには接続しない。

Notification Simulator は DBへの永続化、Inbox、Outbox、重複排除を持たない。

また、通知成功・通知失敗を表す result message を Ordering Context へ返さない。

したがって、RabbitMQ の at-least-once delivery により同じ message が再配送された場合、同じ通知シミュレーションの log が再度出力される可能性がある。

---

## 18. パッケージ構成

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

`ordering`、`inventory`、`payment`、`notification` は、それぞれ業務上の境界を表す module である。

`ordering.domain` には `Order` 集約や DomainEvent などのドメインモデルを配置する。

`ordering.application` には、Application Service、Port、Outbox、受信 message の処理済み記録、外部結果処理、楽観ロック再試行、Inspection View など、Ordering Context のユースケースを実行するための要素を配置する。

`ordering.infrastructure` には、DB、RabbitMQ、ID生成、設定、定期実行など、Application 層の Port を実装する外部技術との接続を配置する。

`inventory`、`payment`、`notification` では、Simulator の処理を `application` に、RabbitMQ や設定などの外部技術との接続を `infrastructure` に配置する。

`ordering` から `inventory`、`payment`、`notification` の application component を直接呼び出してはならない。

コンテキスト間の連携は RabbitMQ の message を介して行う。

依存方向を維持するため、将来的には ArchUnit により以下の制約を検査する。

```text
ordering package must not depend on inventory package
ordering package must not depend on payment package
ordering package must not depend on notification package

inventory package must not update ordering persistence directly
payment package must not update ordering persistence directly
notification package must not update ordering persistence directly
```