# KissPressure

X・Instagram・YouTube など「対象アプリ」を開いている間、画面の上に

- 📱 今日すべての対象アプリ（雑魚アプリ）を使った合計時間（秒単位で増えていく）と、それが Anki 何枚分にあたるか（今日の AnkiDroid の使用時間 ÷ 学習枚数で換算。今日まだ Anki をやっていなければ出ない）
- 📚 今日 AnkiDroid で学習したカード枚数（0枚の日は赤）

を表示し続けて、Anki をやるようにプレッシャーをかける Android アプリ。

## 使い方

1. AnkiDroid をインストールしておく
2. このアプリを開き、権限をすべて「許可」
   - 使用状況へのアクセス … 前面アプリと今日の使用時間を知るため
   - 他のアプリの上に重ねて表示 … オーバーレイ表示のため
   - AnkiDroid のデータを読む … 今日の学習枚数を読むため
   - 通知 … 常駐サービスの通知（Android 13+）
   - Android 13 以降で「アプリはアクセスを拒否されました」と出て使用状況・重ねて表示を許可できないときは、一度「許可」を押してブロックされたあと、アプリ情報の︙メニューから「制限付き設定を許可」を選んでからやり直す（アプリ内にも案内を出している）
3. 対象アプリにチェックを入れ、「プレッシャー表示」をオン

再起動後も、オンにしていれば自動で再開する。

## ビルド

### 準備

- JDK 21（`brew install openjdk@21`）
- Android SDK（Platform 37。Android Studio の SDK Manager か `sdkmanager` で入れる）
- `local.properties` に SDK の場所を書く（git 管理外）

  ```properties
  sdk.dir=/Users/<you>/Library/Android/sdk
  ```

以下のコマンドはすべて、先に `export JAVA_HOME=/opt/homebrew/opt/openjdk@21` してから実行する。

### デバッグビルド

```sh
./gradlew testDebugUnitTest    # 単体テスト
./gradlew installDebug         # USB 接続中の端末に入れる
```

デバッグ版のアプリ ID は `do_.eki.yo.kisspressure.debug` で、本番版と同じ端末に並べて入れられる。両方で「プレッシャー表示」をオンにすると帯が2枚出るので、使う方だけオンにする。

### リリースビルド

初回だけ署名鍵を作る。

```sh
scripts/setup-signing.sh
```

鍵は `~/.android/kisspressure-release.jks`、パスワード類はプロジェクト直下の `keystore.properties` に保存される（パスワードはランダム生成で、画面には出ない。どちらも git 管理外）。

> [!WARNING]
> この2つのファイルは必ずバックアップする。なくすと、入っているアプリに上書きでアップデートできなくなり、アンインストール（設定も消える）が必要になる。

ビルドして端末に入れる。

```sh
./gradlew testDebugUnitTest assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

- APK は `app/build/outputs/apk/release/app-release.apk`。R8 でコードを圧縮・難読化している
- `keystore.properties` がないと署名なしの APK になり、端末には入らない
- 配布用に版を上げるときは [app/build.gradle.kts](app/build.gradle.kts) の `versionCode`（毎回 +1）と `versionName` を変える
- 別の鍵で署名された同じアプリ ID が入っていると `INSTALL_FAILED_UPDATE_INCOMPATIBLE` で失敗する。その場合は `adb uninstall do_.eki.yo.kisspressure` してから入れ直す（対象アプリの選択と権限は消える）

### 権限を adb でまとめて付ける

入れ直したあと、設定画面を回らずに権限を付け直せる（デバッグ版なら末尾に `.debug` を付けたアプリ ID で）。

```sh
P=do_.eki.yo.kisspressure
adb shell pm grant $P com.ichi2.anki.permission.READ_WRITE_DATABASE
adb shell pm grant $P android.permission.POST_NOTIFICATIONS
adb shell appops set $P GET_USAGE_STATS allow
adb shell appops set $P SYSTEM_ALERT_WINDOW allow
```

対象アプリの選択と「プレッシャー表示」のオンは、アプリの画面でやり直す。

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
- AnkiDroid は検索結果が0件のとき空の結果ではなく `null` を返すので、`null` は0件として扱う。AnkiDroid に繋がらないときは、プロバイダへの接続を先に確かめて「AnkiDroid に接続できません」と出す

## iOS について

iOS では現状の仕様のままでは作れないため、Android のみ対応にしている。

- 他アプリの上に常時オーバーレイを出す手段がない（Screen Time API でできるのは、アプリを「シールド」でブロックしてカスタム画面を出すところまで）
- アプリ別の使用時間は `DeviceActivityReport` 拡張の中でしか扱えず、通常のアプリ側に持ち出せない
- AnkiMobile には他アプリからデータを読む API がない

iOS 版を作るなら「対象アプリを開くとシールドが出て、今日の枚数を見せたうえで開くかどうか選ばせる」という別の体験になり、ほぼ別アプリとしての実装になる。
