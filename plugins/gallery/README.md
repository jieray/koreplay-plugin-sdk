# 图库

图片浏览插件，是「看漫画 / 看小说 / 看图片 / 听音乐」四个计划里的第一个。底部「图库」进入，设置 → 其他 → 图库进入设置页。

## 用法

- **本地**：点右上角文件夹图标，用系统的目录选择器挑一个目录（SAF），插件列出其中的图片。授权会被持久化，重启后仍可读取；换目录只需重新选一次。
- **网页**：切到「网页」，填入页面地址（可省略 `https://`）。插件抓取页面，用宿主的 `org.jsoup` 解析出 `<img>`、指向图片文件的 `<a href>` 和 `og:image`，相对地址按页面地址补全。
- 网格页懒加载缩略图；点开进入大图，横向翻页，双指缩放、放大后拖动。
- 大图页右上角星标收藏 / 取消收藏；浏览过的图片进入「最近」，最多 60 条，按最近优先去重。
- 设置页可改默认来源（下次打开图库时使用），查看收藏与最近数量，清空缓存与最近浏览。

页面上的「本地 / 网页」切换只影响当前这次浏览，默认来源在设置页里改。

## 界面

| 本地网格 | 大图翻页 | 收藏 | 网页来源 | 设置 |
| --- | --- | --- | --- | --- |
| ![](docs/01-local-grid.png) | ![](docs/02-viewer.png) | ![](docs/03-favorites.png) | ![](docs/05-web.png) | ![](docs/04-settings.png) |

截图来自 `dev-host` 调试宿主（Android 14 模拟器）。

## 实现要点

- 入口 `PluginEntry.register()` 只登记 Tab、设置行和设置页，不建对象、不发请求、不扫磁盘。
- 状态都在 `GallerySession` 里，由 Tab 页面的 `remember` 持有；目录扫描与网页抓取放在 `Dispatchers.IO`。
- 网络层复用宿主的 `okhttp3.OkHttpClient`，图片加载走 `coil3`（`SingletonImageLoader`）；翻页时对相邻页发不带 target 的预取请求，只写缓存。
- 宿主的 SDK 没有导出 `detectTransformGestures` / `calculateZoom`，缩放手势用导出的 `PointerEvent` 自己算两指距离与中心位移。
- 收藏与最近浏览存在 `SharedPreferences`，记录按行、字段 URL 编码，不引入 JSON 依赖。
- `plugin.json` 的 `capabilities` 为 `web.browse`、`local.images`；`requires` 只有 `ui`，DEX 实际引用全部来自宿主导出。

## 验证

```powershell
.\gradlew.bat :plugins:gallery:test
.\gradlew.bat :verifySdk
.\gradlew.bat :plugins:gallery:validatePluginContracts
.\gradlew.bat :plugins:gallery:preparePlugin
```

单元测试覆盖 URL 解析（相对路径、协议相对地址、`srcset`、`og:image`、去重与非图片过滤）、扩展名判断、收藏读写与去重、最近浏览的上限与顺序、翻页索引边界。产物在 `plugins/gallery/build/distribution/gallery-<版本>.unsigned.zip`。

调试宿主需要和正式宿主一样带 `jsoup` 与 ktor 的 android HTTP 引擎，`dev-host/build.gradle` 与模块的 `build.gradle` 已声明这两项。
