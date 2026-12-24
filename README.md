# DaijiaMeter

代驾私单 GPS 里程计价工具。纯本地运行，无后端、无网络权限。

## 编译

1. 推送代码到 GitHub `main` 分支，Actions 自动运行 `Build Debug APK`。
2. 在 Actions 运行记录底部 Artifacts 下载 `daijia-debug-apk`。
3. 需要签名 release 时，先手动运行 `Generate Keystore`，下载 `keystore` artifact。
4. 把 `release.keystore.b64` 的内容写入仓库 Secret：`KEYSTORE_BASE64`。
5. 再添加 Secret：`KEYSTORE_PASSWORD=daijia123456`、`KEY_ALIAS=daijia`、`KEY_PASSWORD=daijia123456`。
6. 手动运行 `Build Release APK`，下载 `daijia-release-apk`。

## 说明

- 定位使用前台服务 `location` 类型，锁屏后仍可继续采集，部分机型可能断点。
- 到达后可在账单页手动修正里程。
- 所有订单、模板、轨迹仅保存在手机本地。
