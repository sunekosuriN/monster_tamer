# 魔物使いのダンジョン攻略 (Monster Tamer)

ブラウザで遊ぶ、ターン制コマンドバトルのダンジョン攻略ゲームです。
全9層のダンジョンを進み、敵モンスターを倒したり仲間にしたりしながらパーティを強くして、最下層のボスを倒せばゲームクリアです。

> **開発中のプロジェクトです。** ゲームはまだ完成しておらず、画面遷移やバトルのロジックに未実装・不具合の部分があります（後述の「現在の状態」を参照）。

## 目的と目標

**目的:** ゲーム制作を通して Java (Spring Boot) への理解を深め、GUI アプリケーション制作を体験すること。

**目標**
1. デバッグ用の主人公で、タイトルからゲームクリアまで正常に動作することを確認する。
2. 味方パーティシステムを実装する。
3. おもしろいと思えるゲームシステムを構築する。

## ゲームの流れ

| 順番 | 画面・層 | 内容 |
| --- | --- | --- |
| 1 | タイトル | クリックするとルール説明へ |
| 2 | ルール説明 | 基本的な仕様を説明 |
| 3 | 技習得 | 5つの技から3つを選んで主人公が習得し、出発 |
| 4 | 1～2層 | はじまりの草原 |
| 5 | 3～4層 | 不気味な森 |
| 6 | 休憩 | 癒しの泉 |
| 7 | 5～6層 | 魔王城入り口 |
| 8 | 7～8層 | ドラゴンの間 |
| 9 | 休憩 | 癒しの泉 |
| 10 | 9層 | 祭壇（ボス戦） |
| 11 | ゲームクリア | |

- 2層進むごとに、より強いモンスターが出現します。
- 戦闘に負けるとゲームオーバーになり、タイトルに戻ります。
- 休憩層（癒しの泉）では、パーティの HP が全回復し、倒れた仲間も蘇生できます。

## 主なルール

- **パーティ:** 主人公（外せません）と、仲間にしたモンスター最大3体の、最大4人パーティです。敵は1～3体で出現します。
- **仲間にする:** 敵モンスターの HP を**ぴったり0**にして倒すと、そのモンスターを仲間にできます。パーティが満員のときは、主人公以外の仲間と入れ替えます。
- **技を覚える:** 仲間にせずに倒した場合は、倒したモンスターの技を1つ選んで主人公が習得できます。主人公が持てる技は5つまでで、超える場合は1つ忘れます。
- **ステータス:** HP、アーマー、攻撃力、素早さの4つです。
  - HP は戦闘が終わっても引き継がれます。
  - アーマーは HP より先に削られる盾のような値で、戦闘ごとに元に戻ります。
  - 素早さの高い順に行動します。
- **技:** モンスターは3つの技を持ちます。技には使用回数の制限があり、戦闘ごとに回復します。補助技による能力の上昇・低下は3ターンで元に戻ります。
- **敵の行動:** ルールベース AI です。モンスターごとに「優先度・条件・発動率・使う技・狙う相手」の行動パターンを DB に持ち、上から順に条件と確率を判定して行動を決めます。どれにも当てはまらなければ通常攻撃をします。

## 技術スタック

| 分類 | 使用技術 |
| --- | --- |
| 言語 | Java 21 |
| フレームワーク | Spring Boot 4.0.2（Spring Web, Spring Data JPA, Validation, DevTools） |
| テンプレート | Thymeleaf |
| フロントエンド | HTML / CSS / JavaScript（`fetch` でバトルAPIを呼び出し） |
| データベース | MySQL 8.0（`mysql-connector-j`） |
| その他 | Lombok, Maven Wrapper |
| 素材 | モンスターや背景の画像、HTML は生成 AI を使って作成 |

## セットアップと起動方法

### 必要なもの

- JDK 21
- MySQL 8.0

### 1. データベースを用意する

モンスター、技、敵パーティ、敵の思考パターンのマスターデータは [`db/monster_tamer_db.sql`](db/monster_tamer_db.sql) にあります（MySQL のダンプ）。

```bash
mysql -u root -p -e "CREATE DATABASE monster_tamer_db CHARACTER SET utf8mb4;"
mysql -u root -p monster_tamer_db < db/monster_tamer_db.sql
```

### 2. 接続情報を環境変数に設定する

DB のユーザー名とパスワードは `application.properties` に直接書かず、環境変数から読み込みます。

```bash
export DB_USERNAME=your_user
export DB_PASSWORD=your_password
```

接続先は `jdbc:mysql://localhost:3306/monster_tamer_db` です。変更する場合は `src/main/resources/application.properties` を編集してください。

### 3. アプリを起動する

```bash
./mvnw spring-boot:run
```

Windows の場合は `mvnw.cmd spring-boot:run` を使います。起動後、ブラウザで http://localhost:8080 を開いてください。

## プロジェクト構成

```
src/main/java/com/example/demo/
├── MonsterTamerApplication.java   # エントリーポイント
├── controller/
│   ├── GameController.java        # 画面遷移（タイトル、技選択、バトル、休憩、クリア、ゲームオーバー）
│   ├── SkillSelectController.java # 技選択後に主人公を生成する API (/api/init-player)
│   └── BattleController.java      # バトル API (/battle/start, /action, /recruit, /finish)
├── service/
│   ├── BattleService.java         # 戦闘開始、ターン進行、勝敗判定、仲間化
│   ├── SkillEngineService.java    # 技の効果（攻撃、回復、バフなど）の計算
│   ├── EnemyAIService.java        # 敵の思考パターンに基づく行動決定
│   ├── MessageService.java        # messages.properties からのメッセージ取得
│   └── DungeonService.java        # ダンジョン進行（未実装）
├── model/                         # 戦闘中の状態（GameState はセッション単位で保持）
├── entity/                        # DB のマスターデータ（JPA エンティティ）
└── repository/                    # Spring Data JPA リポジトリ

src/main/resources/
├── application.properties         # DB・JPA の設定
├── messages.properties            # 画面やバトルログの文言
├── templates/                     # Thymeleaf テンプレート（index, skill_select, battle, rest, game_clear, game_over）
└── static/                        # CSS、battle.js、モンスターや床の画像

db/monster_tamer_db.sql            # DB のスキーマとマスターデータ
```

### データベースのテーブル

| テーブル | 内容 |
| --- | --- |
| `monsters_master` | モンスターの能力値、所持技、画像 |
| `skills_master` | 技の種類、威力、対象、使用回数、説明 |
| `enemy_parties` | 階層ごとの敵パーティの組み合わせと出現率 |
| `enemy_action_patterns` | 敵モンスターの思考パターン（優先度、発動条件、確率、使う技、狙う相手） |

## 現在の状態

まだ完成していません。主に次の部分が未実装、または調整中です。

- ルール説明画面、休憩画面から次の階層へ進む流れ、ゲームクリア・ゲームオーバーへの遷移
- 9層分のダンジョン進行（`DungeonService` は未実装、敵パーティのデータも一部の階層のみ）
- 主人公はテスト用の「デバッグ勇者」（モンスターID 99）を使用中
- 仲間モンスターへの命令、HP をぴったり0にしたときの仲間化、技の習得など、バトルロジックの見直し

## 今後追加したい機能

- ステージクリアごとのポイントで主人公のステータスを強化
- セーブポイント
- モンスターの固有特性、仲間モンスターの技追加や進化
- アイテム、休憩層での商人との取引
- イベント（一定ターン内のボス討伐で追加ステージ、仲間なしでボスに到達したときの特殊演出、黒龍の出現）
- クリア後のリザルト表示
- 状態異常（麻痺、毒）、身代わりや蘇生などの特殊技
- BGM、効果音と音量設定
