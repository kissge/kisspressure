# KissPressure

X・Instagram・YouTube など「対象アプリ」を開いている間、画面の上に

- 📱 今日そのアプリを使った時間（秒単位で増えていく）
- 📚 今日 AnkiDroid で学習したカード枚数（0枚の日は赤）

を表示し続けて、Anki をやるようにプレッシャーをかける Android アプリ。

## 使い方

1. AnkiDroid をインストールしておく
2. このアプリを開き、権限をすべて「許可」
   - 使用状況へのアクセス … 前面アプリと今日の使用時間を知るため
   - 他のアプリの上に重ねて表示 … オーバーレイ表示のため
   - AnkiDroid のデータを読む … 今日の学習枚数を読むため
   - 通知 … 常駐サービスの通知（Android 13+）
3. 対象アプリにチェックを入れ、「プレッシャー表示」をオン

再起動後も、オンにしていれば自動で再開する。

## ビルド

```sh
export JAVA_HOME=/opt/homebrew/opt/openjdk@21
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew installDebug         # 接続中の端末に入れる
./gradlew testDebugUnitTest
```

## 仕組み

| 何を | どうやって |
|---|---|
| 前面アプリの検知・使用時間 | `UsageStatsManager.queryEvents` を常駐サービスが1秒ごとに差分で読み、アプリごとの前面時間を積算（[ScreenTime.kt](app/src/main/java/do_/eki/yo/kisspressure/ScreenTime.kt)）。0時区切り |
| オーバーレイ | `TYPE_APPLICATION_OVERLAY`。タッチは下のアプリに素通し（Android 12+ の制約で不透明度は 0.8） |
| Anki の学習枚数 | Anki 本体と同じく「今日の回答回数」（revlog の行数、手動の日程変更を除く）。AnkiDroid の ContentProvider の `notes_v2`（SQL の条件をそのまま渡せる）に UNION を通して revlog を数える。使えない場合は Anki 検索 `rated:1 card:N` で重複なしカード数を代わりに出す（[AnkiStats.kt](app/src/main/java/do_/eki/yo/kisspressure/AnkiStats.kt)）。対象アプリに入った時と、その後1分ごとに更新 |

### 既知の制約

- Anki の「今日」は Anki の日付区切り（設定の rollover、既定は午前4時）、使用時間は0時区切り
- revlog の読み取りは AnkiDroid の `notes_v2` の実装（2.25.3 で確認）に依存している。将来 AnkiDroid が SQL の扱いを変えると代替の数え方になり、同じカードの再回答を数えないぶん少なめに出る（クローズは c1〜c10 まで）
- 枚数は AnkiDroid 端末内のデータ。PC や iPhone で学習した分は AnkiDroid で同期するまで反映されない
- 読めないときは AnkiDroid の 設定 → 詳細設定 で API が有効になっているか確認

## iOS について

iOS では現状の仕様のままでは作れないため、Android のみ対応にしている。

- 他アプリの上に常時オーバーレイを出す手段がない（Screen Time API でできるのは、アプリを「シールド」でブロックしてカスタム画面を出すところまで）
- アプリ別の使用時間は `DeviceActivityReport` 拡張の中でしか扱えず、通常のアプリ側に持ち出せない
- AnkiMobile には他アプリからデータを読む API がない

iOS 版を作るなら「対象アプリを開くとシールドが出て、今日の枚数を見せたうえで開くかどうか選ばせる」という別の体験になり、ほぼ別アプリとしての実装になる。
