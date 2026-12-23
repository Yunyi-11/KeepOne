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
