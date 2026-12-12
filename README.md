# Nerorium

Jetpack Composeで作られたNavidrome(Subsonic API)向けのAndroidクライアント。

## 機能

- ライブラリの閲覧: アルバム、アーティスト、プレイリスト、検索
- 再生: 再生キュー
- プレイヤー: スワイプ操作に対応。再生情報の表示
- 歌詞: LRCLIBから取得
- お気に入り
- 複数サーバー: 複数のサーバーを保存し切り替え可能
- トランスコーディング: Wi-Fi・モバイルデータ通信時で個別設定可能
- スクロブル(再生記録): ListenBrainzおよび互換サーバーに対応
- 言語: 日本語/English

## 動作要件

- Android 8.0(API 26)以上
- Subsonic API 1.16.1に対応したサーバー(Navidromeで動作確認)

## ビルド

JDK 21とAndroid SDKが必要です。

```sh
./gradlew assembleDebug      # デバッグビルド
./gradlew assembleRelease    # リリースビルド
```

`app/build/outputs/apk/` にAPKが出力されます。リリースビルドは、デバッグ用の署名設定で署名しています。配布する場合は、自分の署名設定に差し替えてください。

初回は `local.properties` に `sdk.dir` を設定してください。

## リリース

`v1.2.3` のようなタグをプッシュすると、GitHub Actionsが署名済みAPKをビルドして、GitHub Releaseに添付します。`v1.2.3-beta.1` のようにハイフンを含むタグは、プレリリースになります。

リポジトリのSecretsに、次の4つを設定してください。

| Secret | 内容 |
|---|---|
| `SIGNING_KEYSTORE_BASE64` | キーストアファイルをbase64エンコードした文字列 |
| `SIGNING_STORE_PASSWORD` | キーストアのパスワード |
| `SIGNING_KEY_ALIAS` | 鍵のエイリアス |
| `SIGNING_KEY_PASSWORD` | 鍵のパスワード |

プッシュとプルリクエストでは、CIがlintとリリースビルドを実行します。

## 技術構成

- Kotlin、Jetpack Compose、Material 3
- Media3(ExoPlayer、MediaSession)
- Navigation Compose、DataStore、Coil、OkHttp、kotlinx.serialization

## 補足

- HTTP(平文)での接続を許可しています。自宅のサーバーなど、ローカルネットワークでの利用を想定しています。
- 歌詞は[LRCLIB](https://lrclib.net)から取得しています。

## ライセンス

[MIT](LICENSE)
