<div align="center">
  <img src="docs/banner.png" alt="KeepOne — Spot similar shots. Keep only the best." width="100%" />
</div>

<div align="center">
  <br />
  <a href="https://github.com/Yunyi-11/KeepOne/releases/latest">
    <img src="https://img.shields.io/github/v/release/Yunyi-11/KeepOne?style=flat-square&color=245F4C&label=Download" alt="Latest Release" />
  </a>
  <img src="https://img.shields.io/badge/Android-11%2B-245F4C?style=flat-square" alt="Android 11+" />
  <img src="https://img.shields.io/badge/Network-100%25%20Offline-2D7A60?style=flat-square" alt="100% Offline" />
  <a href="LICENSE">
    <img src="https://img.shields.io/github/license/Yunyi-11/KeepOne?style=flat-square&color=52645C" alt="MIT License" />
  </a>
  <a href="https://github.com/Yunyi-11/KeepOne/stargazers">
    <img src="https://img.shields.io/github/stars/Yunyi-11/KeepOne?style=flat-square&color=DFAF5A" alt="GitHub Stars" />
  </a>
  <p>
    <a href="#english"><b>English</b></a> &nbsp;·&nbsp; <a href="#中文说明"><b>简体中文</b></a> &nbsp;·&nbsp; <a href="https://github.com/Yunyi-11/KeepOne/releases/latest"><b>Download APK</b></a>
  </p>
</div>

---

<a id="english"></a>
## English

**KeepOne** helps you spot similar shots and keep only the best — a lightweight, **100% offline** Android photo cleaner built in pure native Java with **zero internet permission** and **zero third-party runtime libraries**.

> [!WARNING]
> **Deletion Risk Notice (Read Before Deleting)**
>
> - KeepOne performs deletion via Android's direct delete API (`MediaStore.createDeleteRequest`). **Whether deleted photos remain recoverable in your gallery's "Recently Deleted / Trash" depends on your device manufacturer and OS version.**
> - On some devices (such as tested Huawei HarmonyOS 4.2 devices), confirmed deletions **may permanently remove photos without placing them in the system gallery trash**.
> - Before cleaning important albums on a new device, **test deletion and recovery with a disposable photo copy first**, and keep backups of irreplaceable photos.

### Highlights

- **100% Local & Private**: Declares no internet permission. Image feature hashes are cached locally in the app's private SQLite database for near-instant re-scans.
- **Fast Smart Grouping**: Three similarity levels (**Strict / Standard / Loose**) combining perceptual hashing, luminance structure correlation, color difference, aspect ratio, and a BK-tree index.
- **Safe Two-Step Workflow**:
  1. Swipe up in full-screen preview or select photos in the 4-column grid to stage them in a local **Pending** queue (non-destructive; tap **Keep** anytime to undo).
  2. Open the Pending queue, review your selection, confirm the deletion notice, and authorize Android's system delete prompt (batched up to 200 items per request).
- **Motion Photo Friendly**: Full-resolution zoomable preview with embedded motion photo playback.
- **Bilingual & Minimal**: Automatic English / Chinese language switching with an in-app dropdown switcher, animated 3-step gesture instructions, and full Android Adaptive Icon support.

### Screenshots

| Home | Similar Photos | Preview | Pending Delete |
| :---: | :---: | :---: | :---: |
| <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" width="190" /> | <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" width="190" /> | <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" width="190" /> | <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.png" width="190" /> |

### Why KeepOne?

| | KeepOne | Typical Photo Cleaners |
| :--- | :---: | :---: |
| **Internet permission** | None (100% offline) | Usually required |
| **Ads & subscriptions** | None (free forever) | Frequent ads / paywalls |
| **Third-party SDKs** | Zero | Analytics & ad SDKs |
| **APK size** | ~105 KB | 20–100+ MB |
| **Open source** | MIT License | Closed source |

### Permissions & Privacy

| Permission | Purpose |
| :--- | :--- |
| `READ_MEDIA_IMAGES` *(Android 13+)* | Read local photos to find similar shots |
| `READ_MEDIA_VISUAL_USER_SELECTED` *(Android 14+)* | Support partial / selected photo access |
| `READ_EXTERNAL_STORAGE` *(Android 11–12)* | Read local photos on older Android versions |

**Explicitly NOT requested:** no `INTERNET`, no location, no background tracking, no telemetry, and no account login. All photo analysis runs locally on your device, and feature hashes are stored only inside the app's private database.

### FAQ

<details>
<summary><b>Does KeepOne delete photos immediately when I select them?</b></summary>
<p>No. Swiping up or checking photos only stages them in a local <b>Pending</b> queue. Nothing is touched until you open Pending, review your selection, and confirm Android's system delete prompt.</p>
</details>

<details>
<summary><b>Why doesn't it scan cloud photos or videos?</b></summary>
<p>KeepOne only scans local image files exposed by Android MediaStore. Cloud-only originals and videos are skipped to keep scanning fast and strictly offline.</p>
</details>

<details>
<summary><b>Why is the APK only ~105 KB?</b></summary>
<p>KeepOne is written in pure native Java using standard Android platform APIs—no heavy frameworks, no embedded web views, and zero third-party runtime libraries.</p>
</details>

<details>
<summary><b>How do I get update notifications without internet permission?</b></summary>
<p>You can click <b>Watch → Custom → Releases</b> at the top of this GitHub repository for email alerts, track releases with <a href="https://github.com/ImranR98/Obtainium">Obtainium</a>, or install via F-Droid once listed.</p>
</details>

### Download

- **GitHub Releases**: [Download the latest APK](https://github.com/Yunyi-11/KeepOne/releases/latest) (Android 11+)
- **F-Droid**: Submission metadata included (`fastlane/metadata/android/`)

### Scope & Limitations

- Scans local device images accessible via Android MediaStore; cloud-only originals and videos are not scanned.
- Recommended photo ranking (based on sharpness, exposure, and resolution) is advisory only.
- **Known issue (Huawei HarmonyOS 4.2)**: Tested deletions did not appear in Huawei Gallery's "Recently Deleted". Test with a copy first if you rely on gallery trash recovery.

### Build & Tests

Requires JDK 17, Android 35 SDK, and Android Build Tools 35.0.0:

```sh
PHOTO_JAVA_HOME=/path/to/jdk17 \
PHOTO_ANDROID_JAR=/path/to/android-35/android.jar \
PHOTO_BUILD_TOOLS=/path/to/build-tools/35.0.0 \
PHOTO_KEYSTORE_PASS=your_keystore_password \
./scripts/build.sh
```

```sh
mkdir -p build/tests
javac -encoding UTF-8 -d build/tests \
  app/src/main/java/com/may/phototidy/{Similarity,ScanPeriod,MotionPhoto}.java \
  tests/{SimilarityTest,ScanPeriodTest,MotionPhotoTest}.java
for test in SimilarityTest ScanPeriodTest MotionPhotoTest; do
  java -cp build/tests "com.may.phototidy.$test" || exit 1
done
```

---

<a id="中文说明"></a>
## 简体中文

**留一张（KeepOne）** 是一款专为筛选和清理**相似照片**打造的轻量级 Android 工具，纯 Java 原生开发，**无网络权限、零第三方运行时依赖**（支持 Android 11 及以上）。

> [!WARNING]
> **删除风险提示（使用前必读）**
>
> - 本应用的“删除”操作调用的是 Android 系统的直接删除请求（`MediaStore.createDeleteRequest`），**并非所有机型都会将其移入系统相册的“最近删除/回收站”**。
> - 在部分机型与系统（例如已反馈的华为 HarmonyOS 4.2 设备）上，确认删除后照片**可能直接永久删除且无法从图库回收站恢复**。
> - 首次在你的设备上使用时，**请务必先用无关照片的副本测试删除与恢复流程**；批量删除重要照片前，请确认已做好备份。

### 核心特性

- **纯本地离线**：不申请任何网络权限，不上传任何照片或元数据；图片特征仅缓存在应用私有 SQLite 数据库中，复扫极快。
- **三档相似度**：支持「严格 / 标准 / 宽松」三档分组，综合感知哈希、亮度结构相关性、颜色差异与长宽比，并通过 BK-tree 索引快速聚类。
- **安全两步整理**：
  1. 在相似结果网格中勾选或大图上滑，先加入**待删除暂存清单**（此时不会触碰原图，随时可点保留/撤回）。
  2. 进入右上角「待删除」确认清单后，点击删除才会弹出风险确认并调用系统删除授权（大批量按每批 200 张分批请求）。
- **动态照片与手势引导**：支持原图缩放预览、动态照片播放，以及内置 3 步动态手势说明。
- **双语极简**：自动跟随系统语言切换中英文，并在抽屉菜单内提供下拉切换，完整支持安卓自适应图标。

### 界面预览

| 首页 | 相似照片 | 大图预览 | 待删除核对 |
| :---: | :---: | :---: | :---: |
| <img src="fastlane/metadata/android/zh-CN/images/phoneScreenshots/1.png" width="190" /> | <img src="fastlane/metadata/android/zh-CN/images/phoneScreenshots/2.png" width="190" /> | <img src="fastlane/metadata/android/zh-CN/images/phoneScreenshots/3.png" width="190" /> | <img src="fastlane/metadata/android/zh-CN/images/phoneScreenshots/4.png" width="190" /> |

### 为什么选 KeepOne？

| | 留一张（KeepOne） | 常见商业相册清理 App |
| :--- | :---: | :---: |
| **联网权限** | 无（100% 离线） | 通常需要联网 |
| **广告与订阅** | 无（永久免费） | 常见开屏广告 / 付费订阅 |
| **第三方 SDK** | 零 | 统计与广告 SDK |
| **安装包体积** | 约 105 KB | 20–100+ MB |
| **开源协议** | MIT 开源 | 闭源 |

### 权限与隐私

| 权限 | 用途 |
| :--- | :--- |
| `READ_MEDIA_IMAGES` *(Android 13+)* | 读取本地照片以识别相似图片 |
| `READ_MEDIA_VISUAL_USER_SELECTED` *(Android 14+)* | 支持仅授权部分照片 |
| `READ_EXTERNAL_STORAGE` *(Android 11–12)* | 在旧版 Android 上读取本地照片 |

**明确不申请：** 无 `INTERNET` 联网权限、无定位权限、无后台追踪、无数据上报、无需登录账号。所有照片分析均在本机完成，特征数据仅保存在应用私有数据库中。

### 常见问题（FAQ）

<details>
<summary><b>勾选照片后会立刻删除吗？</b></summary>
<p>不会。在网格勾选或大图上滑只会把照片加入本地<b>「待删除」暂存清单</b>，随时可以保留或撤回。只有进入待删除清单并完成二次确认及系统授权后，才会执行删除。</p>
</details>

<details>
<summary><b>为什么没有扫描云端原图和视频？</b></summary>
<p>为了保持纯离线和快速扫描，留一张仅处理系统 MediaStore 提供的本地图片文件，不包含仅存在于云端的原件或视频。</p>
</details>

<details>
<summary><b>为什么安装包只有约 105 KB？</b></summary>
<p>应用采用纯原生 Java 与 Android 系统自带接口开发，没有引入任何庞大的框架、网页内核或第三方运行时依赖。</p>
</details>

<details>
<summary><b>没有联网权限，后续怎么收到版本更新提醒？</b></summary>
<p>可以在 GitHub 仓库右上角点击 <b>Watch → Custom → Releases</b> 订阅发版通知，或使用 <a href="https://github.com/ImranR98/Obtainium">Obtainium</a> 自动追踪更新，也欢迎等待 F-Droid 收录后自动更新。</p>
</details>

### 使用步骤

1. 从 [GitHub Releases](https://github.com/Yunyi-11/KeepOne/releases/latest) 下载安装 APK（支持 Android 11 及以上，同签名旧版可直接覆盖升级）。
2. 默认扫描「最近 3 个月」，可按需调整扫描时间与相似程度，点击「开始扫描」。
3. 相似照片按组排列在四列网格中，点开大图可跨组左右浏览；上滑或在网格勾选后点击「移到待删除」仅更新暂存清单。
4. 点右上角进入「待删除」，确认无误后点击删除并完成系统授权。

### 功能范围与已知说明

- 扫描范围为系统提供的本地图片（人物、风景、物品、截图均参与），不直接访问仅存于云端的原件或视频。
- 推荐排序综合清晰度、曝光与分辨率，仅作辅助参考。
- **华为 HarmonyOS 4.2 已知情况**：在测试机上无论是系统回收站请求还是直接删除请求，处理后的照片均未出现在华为图库「最近删除」中。如依赖删后恢复，请先用副本实测确认。

---

## License

Released under the [MIT License](LICENSE).
