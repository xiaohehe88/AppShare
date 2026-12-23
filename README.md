# 分享 / 存文件

一个 Android 小工具，把两件事塞进同一个 App、同一个包名（`com.he.appshare`）：

1. **应用分享**：从桌面图标进入，列出手机已安装应用（含系统应用），可搜索、按名称/大小/安装时间排序、长按多选，把 APK 分享出去或保存成安装包；拆分应用自动打成 `.apks`。
2. **存文件**：在系统分享面板里出现（接收任意 `*/*` 内容），一键把文件落到 `Download/存文件`，存完发通知。

## 界面

- 窗口全透明，直接用桌面壁纸当背景（`windowShowWallpaper`）。
- 自绘磨砂玻璃：不依赖系统窗口模糊（国产 ROM 上 `setBlurBehindRadius` 常年失效），而是把壁纸缩图做盒式模糊，用 `BitmapShader` 按控件屏幕坐标取局部，列表滚动时玻璃内容跟着动。
- 选项类控件（分类、排序、搜索框、底部操作条）另用一张「二次模糊」底图，叠高白度，做到只透颜色、不透纹理。

## 构建

需要 JDK 17、Android SDK（compileSdk 35、build-tools 35.0.0）。

```bash
# 1) 签名配置（不入库）
cat > keystore.properties <<EOF
storeFile=../keystore/appshare.jks
storePassword=你的口令
keyAlias=appshare
keyPassword=你的口令
EOF

# 2) 出包
./gradlew :app:assembleRelease
# 产物：app/build/outputs/apk/release/app-release.apk
```

没有 `keystore.properties` 时会退回默认路径 `../keystore/appshare.jks`，口令为空 —— 即不带签名信息，只能出未签名包。

## 目录

```
app/src/main/java/com/he/appshare/
├── MainActivity.java        列表 / 搜索 / 三段筛选 / 多选 / 详情 / 分享
├── AppListAdapter.java      列表适配器，scope 过滤（全部 / 安装应用 / 系统应用）
├── AppRepository.java       扫描已安装包，系统包路径回退
├── ApkSharer.java           复制 APK、打 .apks、保存到下载
├── FileSaver.java           统一落盘到 Download/存文件（MediaStore / 公共目录）
├── ReceiveActivity.java     系统分享面板入口（透明、无图标任务）
├── FolderActivity.java      保存完成后的「文件位置」页，高亮刚保存那条
├── Frosted.java             自绘磨砂：壁纸缩图 + 盒式模糊 + BitmapShader
├── Life.java                前后台计数 + 空闲 90 秒定时结束自身进程
├── KillReceiver.java        空闲闹钟到点，确认无前台界面后 killProcess
├── Ui.java                  dp / 颜色 / 圆角 / 卡片与胶囊样式
└── AppEntry.java            列表数据模型
```

权限：`QUERY_ALL_PACKAGES`、`POST_NOTIFICATIONS`、`WRITE_EXTERNAL_STORAGE`（仅 SDK ≤ 28）。

保存目录：`Download/存文件`；`FileProvider` 授权见 `res/xml/file_paths.xml`。

## 版本记录

| 版本 | 变化 |
|---|---|
| 1.0.0 | 应用列表、搜索、三种排序、多选、详情、分享 |
| 1.1.0 | 默认列出全部应用（含系统），路径回退兜底 |
| 1.2.0 | 合并「存文件」分享入口，目录统一到 `Download/存文件` |
| 1.3.0 | 分享入口独立「禾」图标；保存完成通知；三段筛选 |
| 1.4.0 | 背景全透；控件改白色磨砂；通知点击进系统目录 |
| 1.5.0 | 自绘磨砂替代系统窗口模糊；分类等分 + 文字自适应 |
| 1.6.0 | 玻璃去白只留描边；模糊加档；新增应用内「文件位置」页 |
| 1.7.0 | 选项恢复白色磨砂（白度看不清则回退） |
| 1.8.0 | 模糊半径与遍数上调；「用系统文件管理器打开」改为通栏按钮 |
| 1.9.0 | 打开系统文件夹三级兜底（目录 uri → `*/*` → 下载根） |
| 1.10.0 | 整屏加一层「膜」，玻璃区与背景同色 |
| 1.11.0 | 全面提档：膜 20% 白、选项 60%、卡片 28% |
| 1.12.0 | 选项改用二次模糊底图（约 350px） |
| 1.13.0 | 选项三次模糊（约 500px），白度 75% / 选中 92% |
| 1.14.0 | 选项四次模糊（约 1000px），白度 92% / 选中 98% |
| 1.15.0 | 选项白度 96% / 选中纯白，模糊半径再一档 |
| 1.16.0 | 退到后台 90 秒自动结束自身进程（`Life` + `KillReceiver`，非精确闹钟，无需特殊权限） |
| 1.17.0 | 行内分享按钮：加白底圆片、图标描边加粗、色值加深（夜间换亮蓝） |
| 1.18.0 | 夜间分享按钮蓝色加深到 #4A8CFF、圆底提到 30% 白，解决夜里偏淡 |
| 1.20.0 | 应用名（桌面图标标签）改为「分享」，分享面板入口仍叫「存文件」 |
| 1.19.0 | 包名改为 `com.he.appshare`（包路径 / namespace / applicationId / FileProvider authority / 空闲闹钟 action 全部同步） |

## 说明

- 退到后台 90 秒后 App 会自己结束进程（`Life.DELAY_MS` 可改）；系统已提前回收的话闹钟无事可做，重新打开会重新扫描应用列表。
- 1.19.0 起包名是 `com.he.appshare`，与旧的 `com.doubao.appshare` 是两个独立 App：装上新版后旧版不会自动消失，请手动卸载旧的，否则会有两个图标、分享面板两个「存文件」。
- 仓库不含签名文件与 `local.properties`，clone 后按上面的构建步骤自备 keystore。
- 手机上若还装着旧的独立版「存文件」（`com.doubao.sharesave`），先卸载，否则分享面板会出现两个同名入口。
