package com.may.phototidy;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.util.*;
import android.view.*;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

public final class MainActivity extends Activity {
  private static final int BG = ReviewUi.BG,
      INK = ReviewUi.INK,
      GREEN = ReviewUi.GREEN,
      MUTED = ReviewUi.MUTED;
  private final ExecutorService worker = Executors.newSingleThreadExecutor();
  private static final int SCAN_READERS = 3;
  private final ExecutorService scanReaders = Executors.newFixedThreadPool(SCAN_READERS);
  private final ExecutorService images = Executors.newFixedThreadPool(2);
  private final AtomicBoolean discardScan = new AtomicBoolean();
  private CancellationSignal scanSignal;
  private boolean regrouping, stopping;
  private int accessScope = -1;
  private List<String> scanSnapshot;
  private final LruCache<String, Bitmap> thumbnails =
      new LruCache<String, Bitmap>(24 * 1024 * 1024) {
        @Override
        protected int sizeOf(String k, Bitmap b) {
          return b.getAllocationByteCount();
        }
      };
  private final List<Photo.Group> groups = new ArrayList<>();
  private final List<Photo> scanned = new ArrayList<>(), trash = new ArrayList<>();
  private final ArrayDeque<ArrayList<Uri>> batches = new ArrayDeque<>();
  private FeatureCache cache;
  private LinearLayout root, settings, resultHeader;
  private FrameLayout drawerOverlay;
  private View drawerScrim;
  private LinearLayout drawerPanel, aboutScreen, instructionsScreen, languageDropdown;
  private ImageView languageArrow;
  private GestureDemoView gestureDemo;
  private TextView instructionsCaption, instructionsNote;
  private View[] instructionsDots;
  private Button instructionsNextButton;
  private int instructionsStep;
  private TextView drawerStorage, drawerLanguageSub;
  private boolean drawerOpen, showingAbout, showingInstructions, languageExpanded;
  private ScrollView settingsScroll;
  private TextView busyLabel;
  private Boolean dangerStyle;
  private Button lastResults;
  private TextView resultTitle, emptyResults;
  private boolean results, hasResults, stoppedResult;
  private int analyzedCount, skippedCount;
  private TextView status, summary, scope;
  private Button permissionButton;
  private Button scanButton, cleanButton, modeButton, periodButton;
  private String periodKey;
  private ProgressBar progress;
  private FastPhotoGrid list;
  private boolean compactPhotoGrid;
  private ReviewQueue.Badge queueBadge, settingsQueueBadge;
  private final Map<Photo, Photo.Group> photoGroups = new HashMap<>();
  private Button withdrawButton;
  private ImageButton selectAllQueue;
  private ResultScroll resultScroll;
  private boolean reviewingQueue, returnToResults;
  private final List<Photo> queuePhotos = new ArrayList<>();
  private final List<Photo> visiblePhotos = new ArrayList<>();
  private final Set<String> queueSelection = new HashSet<>();
  private GroupAdapter adapter;
  private boolean scanning, showingTrash, operating, restoring;
  private int level = 1, verifiedCount;
  private ArrayList<Uri> activeBatch = new ArrayList<>();
  private String notice = "", scanReport = "";

  @Override
  protected void attachBaseContext(Context newBase) {
    super.attachBaseContext(AppLocale.wrap(newBase));
  }

  @Override
  public void onCreate(Bundle state) {
    super.onCreate(state);
    cache = new FeatureCache(this);
    level = getPreferences(0).getInt("level", 1);
    periodKey = getPreferences(0).getString("period", "3months");
    accessScope = photoAccess();
    if (state != null) {
      ArrayList<String> saved = state.getStringArrayList("batch");
      if (saved != null) for (String s : saved) activeBatch.add(Uri.parse(s));
      restoring = state.getBoolean("restoring");
      reviewingQueue = state.getBoolean("reviewingQueue");
      operating = !activeBatch.isEmpty();
    }
    buildScreen();
    if (reviewingQueue && !operating) loadQueue();
  }

  @Override
  protected void onSaveInstanceState(Bundle out) {
    super.onSaveInstanceState(out);
    ArrayList<String> uris = new ArrayList<>();
    for (Uri u : activeBatch) uris.add(u.toString());
    out.putStringArrayList("batch", uris);
    out.putBoolean("restoring", restoring);
    out.putBoolean("reviewingQueue", reviewingQueue);
  }

  @Override
  protected void onDestroy() {
    discardScan.set(true);
    if (scanSignal != null) scanSignal.cancel();
    worker.execute(cache::close);
    worker.shutdown();
    images.shutdownNow();
    scanReaders.shutdownNow();
    super.onDestroy();
  }

  @Override
  protected void onResume() {
    super.onResume();
    int current = photoAccess();
    if (current != accessScope) {
      accessScope = current;
      invalidateScanAccess();
    } else if (current == 1 && scanSnapshot != null) {
      // The visible selection can change while the permission bits stay the same.
      List<String> previous = scanSnapshot;
      ScanPeriod period = currentPeriod();
      worker.execute(
          () -> {
            boolean same;
            try {
              same = previous.equals(snapshot(queryPhotos(period)));
            } catch (RuntimeException e) {
              same = false;
            }
            if (!same)
              ui(
                  () -> {
                    if (scanSnapshot == previous) invalidateScanAccess();
                  });
          });
    }
    refresh();
  }

  private void invalidateScanAccess() {
    if (scanning) {
      discardScan.set(true);
      stopping = true;
      if (scanSignal != null) scanSignal.cancel();
    }
    clearScanResults();
    thumbnails.evictAll();
    notice = getString(R.string.notice_access_changed);
    refresh();
  }

  private void clearScanResults() {
    groups.clear();
    scanned.clear();
    scanSnapshot = null;
    hasResults = results = stoppedResult = false;
    returnToResults = false;
    resultScroll = null;
    analyzedCount = skippedCount = 0;
    scanReport = "";
  }

  private void ui(Runnable r) {
    runOnUiThread(
        () -> {
          if (!isDestroyed()) r.run();
        });
  }

  private int dp(float n) {
    return Math.round(n * getResources().getDisplayMetrics().density);
  }

  private GradientDrawable shape(int color, int border) {
    GradientDrawable d = new GradientDrawable();
    d.setColor(color);
    d.setCornerRadius(dp(18));
    if (border != 0) d.setStroke(dp(2), border);
    return d;
  }

  private TextView text(String value, int size, int color) {
    TextView t = new TextView(this);
    t.setText(value);
    t.setTextSize(size);
    t.setTextColor(color);
    return t;
  }

  private Button button(String value, boolean filled) {
    return ReviewUi.button(
        this, value, filled ? ReviewUi.Action.PRIMARY : ReviewUi.Action.SECONDARY);
  }

  private LinearLayout column() {
    LinearLayout v = new LinearLayout(this);
    v.setOrientation(LinearLayout.VERTICAL);
    return v;
  }

  private void buildScreen() {
    FrameLayout container = new FrameLayout(this);
    root = column();
    root.setBackgroundColor(BG);
    root.setClipToPadding(false);
    root.setPadding(dp(16), dp(8), dp(16), dp(12));
    container.addView(root, new FrameLayout.LayoutParams(-1, -1));
    setContentView(container);
    settings = column();
    settingsScroll = new ScrollView(this);
    settingsScroll.setFillViewport(true);
    settingsScroll.addView(settings);
    root.addView(settingsScroll, new LinearLayout.LayoutParams(-1, 0, 1));
    LinearLayout heading = new LinearLayout(this);
    heading.setGravity(Gravity.CENTER_VERTICAL);
    ImageButton menuButton =
        ReviewUi.control(this, ReviewUi.Icon.MENU, getString(R.string.cd_open_menu), INK);
    menuButton.setOnClickListener(v -> openDrawer());
    LinearLayout.LayoutParams menuLayout = new LinearLayout.LayoutParams(dp(44), dp(48));
    menuLayout.setMarginStart(-dp(8));
    menuLayout.setMarginEnd(dp(4));
    heading.addView(menuButton, menuLayout);
    TextView title = text(getString(R.string.app_name), 24, INK);
    title.setTypeface(null, Typeface.BOLD);
    heading.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
    settingsQueueBadge = new ReviewQueue.Badge(this, INK);
    settingsQueueBadge.setOnClickListener(v -> openQueue());
    heading.addView(settingsQueueBadge, new LinearLayout.LayoutParams(dp(52), dp(48)));
    settings.addView(heading);
    TextView slogan = text(getString(R.string.app_slogan), 14, MUTED);
    slogan.setPadding(0, dp(4), 0, 0);
    settings.addView(slogan);
    TextView filterHeading = text(getString(R.string.scan_settings), 17, INK);
    filterHeading.setTypeface(null, Typeface.BOLD);
    filterHeading.setPadding(0, dp(20), 0, 0);
    settings.addView(filterHeading);
    periodButton =
        button(getString(R.string.period_button_format, periodLabel(periodKey)), false);
    LinearLayout.LayoutParams periodLayout = new LinearLayout.LayoutParams(-1, -2);
    periodLayout.topMargin = dp(12);
    settings.addView(periodButton, periodLayout);
    periodButton.setCompoundDrawablesRelativeWithIntrinsicBounds(
        null, null, ReviewUi.glyph(this, ReviewUi.Icon.DOWN, GREEN, 20), null);
    periodButton.setCompoundDrawablePadding(dp(8));
    periodButton.setOnClickListener(v -> choosePeriod());
    modeButton = button(getString(R.string.mode_button_format, modeName()), false);
    LinearLayout.LayoutParams modeLayout = new LinearLayout.LayoutParams(-1, -2);
    modeLayout.topMargin = dp(8);
    settings.addView(modeButton, modeLayout);
    scope = text("", 13, MUTED);
    scope.setPadding(0, dp(12), 0, 0);
    settings.addView(scope);
    permissionButton = button(getString(R.string.change_photo_permission), false);
    settings.addView(permissionButton);
    permissionButton.setOnClickListener(
        v ->
            new AlertDialog.Builder(this)
                .setTitle(R.string.photo_permission_dialog_title)
                .setItems(
                    new String[] {
                      getString(R.string.photo_permission_reselect),
                      getString(R.string.photo_permission_open_settings)
                    },
                    (d, index) -> {
                      if (index == 0) requestPhotoAccess(12);
                      else openPermissionSettings();
                    })
                .show());
    scanButton = button(getString(R.string.action_start_scan), true);
    LinearLayout.LayoutParams scanLayout = new LinearLayout.LayoutParams(-1, -2);
    scanLayout.topMargin = dp(20);
    settings.addView(scanButton, scanLayout);
    summary = text("", 20, INK);
    summary.setTypeface(null, Typeface.BOLD);
    summary.setPadding(0, dp(20), 0, 0);
    settings.addView(summary);
    status = text(notice, 13, MUTED);
    status.setPadding(0, dp(8), 0, dp(12));
    settings.addView(status);
    progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
    progress.setVisibility(View.GONE);
    settings.addView(progress, new LinearLayout.LayoutParams(-1, dp(4)));
    lastResults = button(getString(R.string.action_last_results), false);
    settings.addView(lastResults);
    lastResults.setOnClickListener(
        v -> {
          results = true;
          refresh();
        });
    resultHeader = new LinearLayout(this);
    resultHeader.setGravity(Gravity.CENTER_VERTICAL);
    ImageButton back =
        ReviewUi.control(this, ReviewUi.Icon.BACK, getString(R.string.cd_back), INK);
    back.setOnClickListener(v -> onBackPressed());
    resultHeader.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));
    resultTitle = text("", 16, INK);
    resultTitle.setTypeface(null, Typeface.BOLD);
    resultTitle.setPadding(dp(8), 0, 0, 0);
    resultHeader.addView(resultTitle, new LinearLayout.LayoutParams(0, -2, 1));
    queueBadge = new ReviewQueue.Badge(this, INK);
    queueBadge.setOnClickListener(v -> openQueue());
    resultHeader.addView(queueBadge, new LinearLayout.LayoutParams(dp(52), dp(48)));
    selectAllQueue =
        ReviewUi.control(
            this,
            ReviewUi.Icon.OUTLINE_CIRCLE,
            getString(R.string.cd_select_all_queue),
            INK);
    selectAllQueue.setOnClickListener(v -> toggleAllQueuedPhotos());
    resultHeader.addView(selectAllQueue, new LinearLayout.LayoutParams(dp(52), dp(48)));
    root.addView(resultHeader);
    emptyResults = text("", 15, MUTED);
    emptyResults.setGravity(Gravity.CENTER);
    root.addView(emptyResults);
    emptyResults.setPadding(dp(12), dp(24), dp(12), dp(24));
    busyLabel = text(getString(R.string.busy_processing), 14, MUTED);
    busyLabel.setGravity(Gravity.CENTER);
    busyLabel.setPadding(0, dp(8), 0, dp(8));
    busyLabel.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    root.addView(busyLabel);
    list = new FastPhotoGrid(this);
    list.setNumColumns(3);
    list.setHorizontalSpacing(dp(6));
    list.setVerticalSpacing(dp(6));
    list.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
    list.setCacheColorHint(BG);
    list.setClipToPadding(false);
    list.setPadding(0, dp(10), dp(27), dp(12));
    list.setSelector(android.R.color.transparent);
    adapter = new GroupAdapter();
    list.setAdapter(adapter);
    root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
    withdrawButton = button(getString(R.string.action_withdraw), false);
    root.addView(withdrawButton, new LinearLayout.LayoutParams(-1, -2));
    withdrawButton.setOnClickListener(
        v -> {
          Set<String> queued = ReviewQueue.read(this);
          queued.removeAll(queueSelection);
          ReviewQueue.write(this, queued);
          queueSelection.clear();
          refresh();
        });
    cleanButton = button(getString(R.string.action_move_to_trash), true);
    LinearLayout.LayoutParams actionLayout = new LinearLayout.LayoutParams(-1, -2);
    actionLayout.topMargin = dp(8);
    root.addView(cleanButton, actionLayout);
    scanButton.setOnClickListener(
        v -> {
          if (scanning) stopScan();
          else requestScan();
        });
    modeButton.setOnClickListener(v -> chooseLevel());
    cleanButton.setOnClickListener(v -> submitSelection());
    buildAboutScreen(container);
    buildInstructionsScreen(container);
    buildDrawer(container);
    refresh();
  }

  private ImageView roundedLogo(int sizeDp, int radiusDp) {
    ImageView logo = new ImageView(this);
    logo.setImageResource(R.drawable.ic_launcher);
    logo.setScaleType(ImageView.ScaleType.CENTER_CROP);
    logo.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    logo.setClipToOutline(true);
    logo.setOutlineProvider(
        new ViewOutlineProvider() {
          @Override
          public void getOutline(View view, Outline outline) {
            outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(radiusDp));
          }
        });
    logo.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
    return logo;
  }

  private String storageSummary() {
    try {
      StatFs stat = new StatFs(Environment.getDataDirectory().getPath());
      long total = stat.getTotalBytes();
      long free = stat.getAvailableBytes();
      return getString(R.string.storage_summary, size(free), size(total));
    } catch (RuntimeException ignored) {
      return "";
    }
  }

  private View dividerLine() {
    View line = new View(this);
    line.setBackgroundColor(0x18192a24);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Math.max(1, dp(1)));
    lp.topMargin = dp(8);
    lp.bottomMargin = dp(8);
    line.setLayoutParams(lp);
    return line;
  }

  private LinearLayout menuItemRow(
      ReviewUi.Icon icon, String titleText, String subtitleText, View.OnClickListener onClick) {
    LinearLayout row = new LinearLayout(this);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setPadding(dp(16), dp(12), dp(12), dp(12));
    row.setMinimumHeight(dp(50));
    if (onClick != null) {
      row.setBackground(ReviewUi.ripple(this, Color.TRANSPARENT, INK, 12));
      row.setClickable(true);
      row.setFocusable(true);
      row.setOnClickListener(onClick);
    }
    ImageView glyph = new ImageView(this);
    glyph.setImageDrawable(ReviewUi.glyph(this, icon, MUTED, 20));
    glyph.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(22), dp(22));
    iconLp.setMarginEnd(dp(14));
    row.addView(glyph, iconLp);
    LinearLayout texts = column();
    TextView titleView = text(titleText, 15, INK);
    texts.addView(titleView);
    if (subtitleText != null) {
      TextView sub = text(subtitleText, 12, MUTED);
      sub.setPadding(0, dp(2), 0, 0);
      texts.addView(sub);
      row.setTag(sub);
    }
    row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
    return row;
  }

  private void buildDrawer(FrameLayout container) {
    drawerOverlay = new FrameLayout(this);
    drawerOverlay.setVisibility(View.GONE);
    drawerScrim = new View(this);
    drawerScrim.setBackgroundColor(0x66000000);
    drawerScrim.setOnClickListener(v -> closeDrawer());
    drawerOverlay.addView(drawerScrim, new FrameLayout.LayoutParams(-1, -1));

    int drawerWidth = Math.max(dp(190), getResources().getDisplayMetrics().widthPixels / 2);
    drawerPanel = column();
    drawerPanel.setBackgroundColor(0xfffcfdfb);
    drawerPanel.setElevation(dp(12));
    drawerPanel.setClickable(true);
    drawerPanel.setPadding(0, dp(24), 0, dp(16));

    LinearLayout brand = column();
    brand.setPadding(dp(16), dp(8), dp(16), dp(12));
    brand.addView(roundedLogo(48, 12));
    TextView name = text(getString(R.string.app_name), 18, INK);
    name.setTypeface(null, Typeface.BOLD);
    name.setPadding(0, dp(10), 0, 0);
    brand.addView(name);
    drawerStorage = text(storageSummary(), 12, MUTED);
    drawerStorage.setPadding(0, dp(4), 0, 0);
    brand.addView(drawerStorage);
    drawerPanel.addView(brand);
    drawerPanel.addView(dividerLine());

    LinearLayout langRow =
        menuItemRow(
            ReviewUi.Icon.GLOBE,
            getString(R.string.menu_language),
            currentLanguageLabel(),
            v -> toggleLanguageDropdown());
    drawerLanguageSub = (TextView) langRow.getTag();
    languageArrow = new ImageView(this);
    languageArrow.setImageDrawable(ReviewUi.glyph(this, ReviewUi.Icon.DOWN, MUTED, 18));
    languageArrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    langRow.addView(languageArrow, new LinearLayout.LayoutParams(dp(20), dp(20)));
    drawerPanel.addView(langRow);

    languageDropdown = column();
    languageDropdown.setVisibility(View.GONE);
    languageDropdown.setBackgroundColor(0xfff2f6f3);
    languageDropdown.setPadding(dp(12), dp(4), dp(8), dp(4));
    String[] tags = {"", "en", "zh"};
    int[] labelIds = {R.string.language_system, R.string.language_en, R.string.language_zh};
    String currentTag = AppLocale.get(this);
    for (int i = 0; i < tags.length; i++) {
      String tag = tags[i];
      boolean selected = tag.equals(currentTag);
      LinearLayout option = new LinearLayout(this);
      option.setGravity(Gravity.CENTER_VERTICAL);
      option.setPadding(dp(36), dp(10), dp(12), dp(10));
      option.setMinimumHeight(dp(42));
      option.setBackground(ReviewUi.ripple(this, Color.TRANSPARENT, INK, 10));
      option.setClickable(true);
      option.setFocusable(true);
      TextView optionLabel = text(getString(labelIds[i]), 14, selected ? GREEN : INK);
      if (selected) optionLabel.setTypeface(null, Typeface.BOLD);
      option.addView(optionLabel, new LinearLayout.LayoutParams(0, -2, 1));
      if (selected) {
        ImageView tick = new ImageView(this);
        tick.setImageDrawable(ReviewUi.glyph(this, ReviewUi.Icon.TICK, GREEN, 16));
        tick.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        option.addView(tick, new LinearLayout.LayoutParams(dp(18), dp(18)));
      }
      option.setOnClickListener(
          v -> {
            closeDrawer();
            if (!tag.equals(AppLocale.get(this))) {
              AppLocale.set(this, tag);
              recreate();
            }
          });
      languageDropdown.addView(option);
    }
    drawerPanel.addView(languageDropdown);

    drawerPanel.addView(
        menuItemRow(
            ReviewUi.Icon.BROOM,
            getString(R.string.menu_clear_cache),
            null,
            v -> {
              closeDrawer();
              clearScanCache();
            }));

    drawerPanel.addView(
        menuItemRow(
            ReviewUi.Icon.INFO,
            getString(R.string.menu_about),
            null,
            v -> {
              closeDrawer();
              openAboutScreen();
            }));

    FrameLayout.LayoutParams panelLp = new FrameLayout.LayoutParams(drawerWidth, -1, Gravity.START);
    drawerOverlay.addView(drawerPanel, panelLp);
    container.addView(drawerOverlay, new FrameLayout.LayoutParams(-1, -1));
  }

  private void toggleLanguageDropdown() {
    languageExpanded = !languageExpanded;
    languageDropdown.setVisibility(languageExpanded ? View.VISIBLE : View.GONE);
    languageArrow.animate().rotation(languageExpanded ? 180f : 0f).setDuration(160).start();
  }

  private void openDrawer() {
    if (drawerOpen) return;
    drawerOpen = true;
    languageExpanded = false;
    languageDropdown.setVisibility(View.GONE);
    languageArrow.setRotation(0f);
    drawerStorage.setText(storageSummary());
    drawerLanguageSub.setText(currentLanguageLabel());
    int width = drawerPanel.getLayoutParams().width;
    drawerOverlay.setVisibility(View.VISIBLE);
    drawerScrim.setAlpha(0f);
    drawerPanel.setTranslationX(-width);
    drawerScrim.animate().alpha(1f).setDuration(200).start();
    drawerPanel
        .animate()
        .translationX(0f)
        .setDuration(200)
        .setInterpolator(new android.view.animation.DecelerateInterpolator())
        .start();
  }

  private void closeDrawer() {
    if (!drawerOpen) return;
    drawerOpen = false;
    int width = drawerPanel.getLayoutParams().width;
    drawerScrim.animate().alpha(0f).setDuration(170).start();
    drawerPanel
        .animate()
        .translationX(-width)
        .setDuration(170)
        .withEndAction(
            () -> {
              if (!drawerOpen) drawerOverlay.setVisibility(View.GONE);
            })
        .start();
  }

  private void buildAboutScreen(FrameLayout container) {
    aboutScreen = column();
    aboutScreen.setBackgroundColor(BG);
    aboutScreen.setVisibility(View.GONE);
    aboutScreen.setClickable(true);
    aboutScreen.setPadding(dp(16), dp(8), dp(16), dp(12));

    LinearLayout bar = new LinearLayout(this);
    bar.setGravity(Gravity.CENTER_VERTICAL);
    ImageButton back =
        ReviewUi.control(this, ReviewUi.Icon.BACK, getString(R.string.cd_back), INK);
    back.setOnClickListener(v -> closeAboutScreen());
    LinearLayout.LayoutParams backLp = new LinearLayout.LayoutParams(dp(44), dp(48));
    backLp.setMarginStart(-dp(8));
    bar.addView(back, backLp);
    TextView barTitle = text(getString(R.string.about_title), 18, INK);
    barTitle.setTypeface(null, Typeface.BOLD);
    barTitle.setPadding(dp(8), 0, 0, 0);
    bar.addView(barTitle);
    aboutScreen.addView(bar);

    ScrollView scroll = new ScrollView(this);
    scroll.setFillViewport(true);
    LinearLayout body = column();
    body.setPadding(0, dp(24), 0, dp(20));

    LinearLayout hero = column();
    hero.setGravity(Gravity.CENTER_HORIZONTAL);
    ImageView heroLogo = roundedLogo(68, 16);
    LinearLayout.LayoutParams heroLogoLp = new LinearLayout.LayoutParams(dp(68), dp(68));
    heroLogoLp.gravity = Gravity.CENTER_HORIZONTAL;
    hero.addView(heroLogo, heroLogoLp);
    TextView heroName = text(getString(R.string.app_name), 22, INK);
    heroName.setTypeface(null, Typeface.BOLD);
    heroName.setGravity(Gravity.CENTER);
    heroName.setPadding(0, dp(12), 0, 0);
    hero.addView(heroName, new LinearLayout.LayoutParams(-1, -2));
    TextView heroSlogan = text(getString(R.string.app_slogan), 14, MUTED);
    heroSlogan.setGravity(Gravity.CENTER);
    heroSlogan.setPadding(dp(12), dp(6), dp(12), dp(24));
    hero.addView(heroSlogan, new LinearLayout.LayoutParams(-1, -2));
    body.addView(hero, new LinearLayout.LayoutParams(-1, -2));

    body.addView(
        menuItemRow(
            ReviewUi.Icon.INFO,
            getString(R.string.about_version_title),
            appVersion(),
            null));
    body.addView(
        menuItemRow(
            ReviewUi.Icon.BOOK,
            getString(R.string.menu_instructions),
            null,
            v -> openInstructionsScreen()));
    body.addView(
        menuItemRow(
            ReviewUi.Icon.SHIELD,
            getString(R.string.about_privacy_title),
            getString(R.string.about_privacy_subtitle),
            null));
    body.addView(
        menuItemRow(
            ReviewUi.Icon.CODE,
            getString(R.string.about_license_title),
            getString(R.string.about_license_subtitle),
            null));

    View spacer = new View(this);
    body.addView(spacer, new LinearLayout.LayoutParams(-1, 0, 1));
    TextView footer = text(getString(R.string.about_footer), 12, MUTED);
    footer.setGravity(Gravity.CENTER);
    footer.setPadding(0, dp(24), 0, dp(8));
    body.addView(footer, new LinearLayout.LayoutParams(-1, -2));

    scroll.addView(body);
    aboutScreen.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    container.addView(aboutScreen, new FrameLayout.LayoutParams(-1, -1));
  }

  private void buildInstructionsScreen(FrameLayout container) {
    instructionsScreen = column();
    instructionsScreen.setBackgroundColor(BG);
    instructionsScreen.setVisibility(View.GONE);
    instructionsScreen.setClickable(true);
    instructionsScreen.setPadding(dp(16), dp(8), dp(16), dp(20));

    LinearLayout bar = new LinearLayout(this);
    bar.setGravity(Gravity.CENTER_VERTICAL);
    ImageButton back =
        ReviewUi.control(this, ReviewUi.Icon.BACK, getString(R.string.cd_back), INK);
    back.setOnClickListener(v -> closeInstructionsScreen());
    LinearLayout.LayoutParams backLp = new LinearLayout.LayoutParams(dp(44), dp(48));
    backLp.setMarginStart(-dp(8));
    bar.addView(back, backLp);
    TextView barTitle = text(getString(R.string.instructions_title), 18, INK);
    barTitle.setTypeface(null, Typeface.BOLD);
    barTitle.setPadding(dp(8), 0, 0, 0);
    bar.addView(barTitle);
    instructionsScreen.addView(bar);

    LinearLayout content = column();
    content.setGravity(Gravity.CENTER_VERTICAL);
    content.setPadding(dp(4), dp(12), dp(4), dp(12));
    GestureDetector pagerSwipe =
        new GestureDetector(
            this,
            new GestureDetector.SimpleOnGestureListener() {
              @Override
              public boolean onDown(MotionEvent e) {
                return true;
              }

              @Override
              public boolean onFling(
                  MotionEvent e1, MotionEvent e2, float velocityX, float velocityY) {
                if (e1 == null || e2 == null) return false;
                float dx = e2.getX() - e1.getX();
                float dy = e2.getY() - e1.getY();
                if (Math.abs(dx) > dp(42) && Math.abs(dx) > Math.abs(dy) * 1.2f) {
                  if (dx < 0 && instructionsStep < 2) showInstructionsStep(instructionsStep + 1);
                  else if (dx > 0 && instructionsStep > 0) showInstructionsStep(instructionsStep - 1);
                  return true;
                }
                return false;
              }
            });
    content.setOnTouchListener((v, event) -> pagerSwipe.onTouchEvent(event));

    gestureDemo = new GestureDemoView(this);
    LinearLayout.LayoutParams demoLp = new LinearLayout.LayoutParams(-1, dp(290));
    demoLp.bottomMargin = dp(24);
    content.addView(gestureDemo, demoLp);

    instructionsCaption = text("", 18, INK);
    instructionsCaption.setTypeface(null, Typeface.BOLD);
    instructionsCaption.setGravity(Gravity.CENTER);
    instructionsCaption.setPadding(dp(12), 0, dp(12), dp(8));
    content.addView(instructionsCaption, new LinearLayout.LayoutParams(-1, -2));

    instructionsNote = text(getString(R.string.instructions_note), 13, MUTED);
    instructionsNote.setGravity(Gravity.CENTER);
    instructionsNote.setPadding(dp(16), 0, dp(16), dp(20));
    content.addView(instructionsNote, new LinearLayout.LayoutParams(-1, -2));

    LinearLayout dotsRow = new LinearLayout(this);
    dotsRow.setGravity(Gravity.CENTER);
    instructionsDots = new View[3];
    for (int i = 0; i < 3; i++) {
      int index = i;
      View dot = new View(this);
      LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(8), dp(8));
      dotLp.setMargins(dp(5), dp(6), dp(5), dp(6));
      dot.setOnClickListener(v -> showInstructionsStep(index));
      dotsRow.addView(dot, dotLp);
      instructionsDots[i] = dot;
    }
    content.addView(dotsRow, new LinearLayout.LayoutParams(-1, -2));

    instructionsScreen.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));

    instructionsNextButton = button(getString(R.string.action_next), true);
    instructionsNextButton.setOnClickListener(
        v -> {
          if (instructionsStep < 2) showInstructionsStep(instructionsStep + 1);
          else closeInstructionsScreen();
        });
    instructionsScreen.addView(instructionsNextButton, new LinearLayout.LayoutParams(-1, -2));

    showInstructionsStep(0);
    container.addView(instructionsScreen, new FrameLayout.LayoutParams(-1, -1));
  }

  private void showInstructionsStep(int step) {
    instructionsStep = step;
    int[] captions = {
      R.string.instructions_line_1, R.string.instructions_line_2, R.string.instructions_line_3
    };
    instructionsCaption.setText(captions[step]);
    instructionsNote.setVisibility(step == 2 ? View.VISIBLE : View.INVISIBLE);
    instructionsNextButton.setText(step < 2 ? R.string.action_next : R.string.action_ok);
    for (int i = 0; i < instructionsDots.length; i++) {
      boolean active = i == step;
      View dot = instructionsDots[i];
      LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) dot.getLayoutParams();
      lp.width = dp(active ? 20 : 8);
      dot.setLayoutParams(lp);
      dot.setBackground(ReviewUi.surface(active ? GREEN : 0x33245f4c, dp(4)));
    }
    gestureDemo.setStep(step);
  }

  private void openInstructionsScreen() {
    showingInstructions = true;
    showInstructionsStep(0);
    instructionsScreen.setVisibility(View.VISIBLE);
    gestureDemo.start();
  }

  private void closeInstructionsScreen() {
    showingInstructions = false;
    gestureDemo.stop();
    instructionsScreen.setVisibility(View.GONE);
  }

  private void openAboutScreen() {
    showingAbout = true;
    aboutScreen.setVisibility(View.VISIBLE);
  }

  private void closeAboutScreen() {
    showingAbout = false;
    aboutScreen.setVisibility(View.GONE);
  }

  private String appVersion() {
    try {
      String version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
      return version == null ? "" : version;
    } catch (PackageManager.NameNotFoundException ignored) {
      return "";
    }
  }

  private String currentLanguageLabel() {
    String tag = AppLocale.get(this);
    if ("en".equals(tag)) return getString(R.string.language_en);
    if ("zh".equals(tag)) return getString(R.string.language_zh);
    return getString(R.string.language_system);
  }

  private void chooseLanguage() {
    String[] tags = {"", "en", "zh"};
    String[] labels = {
      getString(R.string.language_system),
      getString(R.string.language_en),
      getString(R.string.language_zh)
    };
    String current = AppLocale.get(this);
    int checked = "en".equals(current) ? 1 : "zh".equals(current) ? 2 : 0;
    new AlertDialog.Builder(this)
        .setTitle(R.string.settings_language_title)
        .setSingleChoiceItems(
            labels,
            checked,
            (d, which) -> {
              d.dismiss();
              if (!tags[which].equals(current)) {
                AppLocale.set(this, tags[which]);
                recreate();
              }
            })
        .show();
  }

  private void clearScanCache() {
    if (scanning || operating) return;
    worker.execute(
        () -> {
          try {
            cache.clear();
          } catch (android.database.sqlite.SQLiteException ignored) {
          }
          ui(
              () -> {
                thumbnails.evictAll();
                Toast.makeText(this, R.string.toast_cache_cleared, Toast.LENGTH_SHORT).show();
              });
        });
  }

  private ScanPeriod currentPeriod() {
    return ScanPeriod.of(periodKey, java.time.LocalDate.now(), java.time.ZoneId.systemDefault());
  }

  @Override
  public void onBackPressed() {
    if (drawerOpen) {
      closeDrawer();
      return;
    }
    if (showingInstructions) {
      closeInstructionsScreen();
      return;
    }
    if (showingAbout) {
      closeAboutScreen();
      return;
    }
    if (operating) return;
    if (reviewingQueue) {
      reviewingQueue = false;
      results = returnToResults;
      refresh();
      restoreResultsScroll();
      return;
    }
    if (showingTrash || results) {
      showingTrash = false;
      results = false;
      refresh();
    } else super.onBackPressed();
  }

  private int periodRowHeight() {
    return Math.max(48, Math.round(23 * getResources().getConfiguration().fontScale) + 20);
  }

  private void choosePeriod() {
    ListView rows = new ListView(this);
    PopupWindow popup =
        new PopupWindow(rows, periodButton.getWidth(), dp(5 * periodRowHeight()), true);
    popup.setBackgroundDrawable(shape(Color.WHITE, 0));
    popup.setOutsideTouchable(true);
    popup.setElevation(dp(4));
    showPeriodRows(popup, rows, Arrays.asList("all", "month", "3months", "year", "years"), false);
    popup.showAsDropDown(periodButton);
  }

  private void showPeriodRows(PopupWindow popup, ListView rows, List<String> keys, boolean years) {
    rows.setAdapter(
        new ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, keys) {
          @Override
          public View getView(int position, View recycled, ViewGroup parent) {
            String key = getItem(position);
            String label;
            switch (key) {
              case "years":
                label = getString(R.string.period_by_year);
                break;
              case "back":
                label = getString(R.string.period_back);
                break;
              case "loading":
                label = getString(R.string.period_loading_years);
                break;
              case "empty":
                label = getString(R.string.period_no_years);
                break;
              case "permission":
                label = getString(R.string.period_allow_for_years);
                break;
              case "error":
                label = getString(R.string.period_years_error);
                break;
              default:
                label = periodLabel(key);
            }
            return menuRow(label, key.equals(periodKey), "years".equals(key), "back".equals(key));
          }
        });
    rows.setDivider(null);
    popup.setHeight(dp(periodRowHeight() * Math.min(5, keys.size())));
    if (popup.isShowing()) popup.update(periodButton.getWidth(), popup.getHeight());
    rows.setOnItemClickListener(
        (parent, view, index, id) -> {
          String key = keys.get(index);
          if ("back".equals(key)) {
            showPeriodRows(
                popup, rows, Arrays.asList("all", "month", "3months", "year", "years"), false);
          } else if ("years".equals(key)) {
            if (!hasAccess()) {
              showPeriodRows(popup, rows, Arrays.asList("back", "permission"), true);
              return;
            }
            showPeriodRows(popup, rows, Arrays.asList("back", "loading"), true);
            worker.execute(
                () -> {
                  List<String> available = new ArrayList<>();
                  available.add("back");
                  try {
                    SortedSet<Integer> found = new TreeSet<>(Collections.reverseOrder());
                    java.time.ZoneId zone = java.time.ZoneId.systemDefault();
                    for (Photo photo :
                        queryPhotos(ScanPeriod.of("all", java.time.LocalDate.now(), zone))) {
                      if (photo.date == 0) continue;
                      int year = java.time.Instant.ofEpochMilli(photo.date).atZone(zone).getYear();
                      if (year >= 1900 && year <= 9998) found.add(year);
                    }
                    for (int year : found) available.add(String.valueOf(year));
                    if (found.isEmpty()) available.add("empty");
                  } catch (RuntimeException e) {
                    available.add("error");
                  }
                  ui(
                      () -> {
                        if (popup.isShowing() && "loading".equals(rows.getAdapter().getItem(1))) {
                          showPeriodRows(popup, rows, available, true);
                        }
                      });
                });
          } else if ("permission".equals(key)) {
            popup.dismiss();
            requestPhotoAccess(11);
          } else if (!years || Character.isDigit(key.charAt(0))) {
            popup.dismiss();
            changePeriod(key);
          }
        });
  }

  private String periodLabel(String key) {
    switch (key) {
      case "all":
        return getString(R.string.period_all);
      case "month":
        return getString(R.string.period_month);
      case "3months":
        return getString(R.string.period_3months);
      case "year":
        return getString(R.string.period_year);
      default:
        return getString(R.string.period_specific_year, key);
    }
  }

  private void changePeriod(String key) {
    if (key.equals(periodKey)) return;
    boolean rescan = hasResults && hasAccess();
    periodKey = key;
    getPreferences(0).edit().putString("period", key).apply();
    clearScanResults();
    periodButton.setText(getString(R.string.period_button_format, periodLabel(periodKey)));
    notice = "";
    if (rescan) startScan();
    else refresh();
  }

  private String modeName() {
    int[] ids = {R.string.mode_strict, R.string.mode_standard, R.string.mode_loose};
    return getString(ids[level]);
  }

  private View menuRow(String label, boolean selected, boolean forward, boolean back) {
    LinearLayout row = new LinearLayout(this);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setPadding(dp(16), dp(8), dp(12), dp(8));
    row.setMinimumHeight(dp(periodRowHeight()));
    row.setLayoutParams(new AbsListView.LayoutParams(-1, -2));
    row.setActivated(selected);
    row.setAccessibilityDelegate(
        new View.AccessibilityDelegate() {
          @Override
          public void onInitializeAccessibilityNodeInfo(
              View view, android.view.accessibility.AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(view, info);
            if (!forward && !back && !label.endsWith("…")) {
              info.setCheckable(true);
              info.setChecked(selected);
            }
          }
        });
    TextView labelView = text(label, 15, INK);
    row.addView(labelView, new LinearLayout.LayoutParams(0, -2, 1));
    ImageView trailing = new ImageView(this);
    trailing.setScaleType(ImageView.ScaleType.CENTER);
    trailing.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    if (selected || forward || back) {
      ReviewUi.Icon icon = selected ? ReviewUi.Icon.TICK : ReviewUi.Icon.CHEVRON;
      trailing.setImageDrawable(ReviewUi.glyph(this, icon, selected ? GREEN : MUTED, 18));
      if (back) trailing.setRotation(180);
    }
    row.addView(trailing, new LinearLayout.LayoutParams(dp(32), dp(24)));
    return row;
  }

  private void chooseLevel() {
    String[] levels = {
      getString(R.string.mode_option_strict),
      getString(R.string.mode_option_standard),
      getString(R.string.mode_option_loose)
    };
    ListView rows = new ListView(this);
    PopupWindow popup =
        new PopupWindow(rows, modeButton.getWidth(), dp(levels.length * periodRowHeight()), true);
    popup.setBackgroundDrawable(shape(Color.WHITE, 0));
    popup.setOutsideTouchable(true);
    popup.setElevation(dp(4));
    rows.setDivider(null);
    rows.setAdapter(
        new ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, levels) {
          @Override
          public View getView(int index, View recycled, ViewGroup parent) {
            return menuRow(levels[index], index == level, false, false);
          }
        });
    rows.setOnItemClickListener(
        (parent, view, index, id) -> {
          popup.dismiss();
          if (level == index) return;
          level = index;
          getPreferences(0).edit().putInt("level", index).apply();
          modeButton.setText(getString(R.string.mode_button_format, modeName()));
          if (!scanned.isEmpty()) regroup();
        });
    popup.showAsDropDown(modeButton);
  }

  private int photoAccess() {
    if (Build.VERSION.SDK_INT < 33)
      return checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE)
              == PackageManager.PERMISSION_GRANTED
          ? 2
          : 0;
    if (checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES)
        == PackageManager.PERMISSION_GRANTED) return 2;
    return Build.VERSION.SDK_INT >= 34
            && checkSelfPermission(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                == PackageManager.PERMISSION_GRANTED
        ? 1
        : 0;
  }

  private boolean hasAccess() {
    return photoAccess() != 0;
  }

  private void requestPhotoAccess(int requestCode) {
    String[] permissions =
        Build.VERSION.SDK_INT >= 34
            ? new String[] {
              Manifest.permission.READ_MEDIA_IMAGES,
              Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            }
            : Build.VERSION.SDK_INT >= 33
                ? new String[] {Manifest.permission.READ_MEDIA_IMAGES}
                : new String[] {Manifest.permission.READ_EXTERNAL_STORAGE};
    if (!hasAccess()
        && getPreferences(0).getBoolean("askedPhotos", false)
        && !shouldShowRequestPermissionRationale(permissions[0])) {
      openPermissionSettings();
      return;
    }
    requestPermissions(permissions, requestCode);
  }

  private void openPermissionSettings() {
    startActivity(
        new Intent(
            android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:" + getPackageName())));
  }

  private void requestScan() {
    if (!hasAccess()) {
      requestPhotoAccess(10);
      return;
    }
    startScan();
  }

  @Override
  public void onRequestPermissionsResult(int request, String[] p, int[] results) {
    super.onRequestPermissionsResult(request, p, results);
    if (request < 10 || request > 12 || results.length == 0) return;
    getPreferences(0).edit().putBoolean("askedPhotos", true).apply();
    if (photoAccess() != accessScope) {
      accessScope = photoAccess();
      invalidateScanAccess();
    }
    if (request == 11 && hasAccess()) choosePeriod();
    if (request == 10) {
      if (hasAccess()) requestScan();
      else {
        notice = getString(R.string.notice_permission_denied);
        refresh();
      }
    }
  }

  private List<Photo> queryPhotos(ScanPeriod period) {
    return queryPhotos(period, null);
  }

  private List<Photo> queryPhotos(ScanPeriod period, CancellationSignal signal) {
    List<Photo> result = new ArrayList<>();
    Uri collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL);
    String[] fields = {
      "_id",
      "_display_name",
      "_size",
      "date_modified",
      "datetaken",
      "width",
      "height",
      "orientation",
      "generation_modified",
      "date_added",
      "volume_name"
    };
    // Compare numeric timestamps here. MediaStore binds selection arguments as text,
    // and SQLite does not assign numeric affinity to a CASE expression.
    try (Cursor c =
        getContentResolver()
            .query(
                collection,
                fields,
                "is_trashed=0 AND is_pending=0",
                null,
                "datetaken DESC, _id DESC",
                signal)) {
      if (c == null) throw new IllegalStateException("MediaStore query returned null");
      while (c.moveToNext()) {
        if (signal != null) signal.throwIfCanceled();
        long taken = c.getLong(4);
        long added = c.getLong(9);
        long date = taken != 0 ? taken : (added > 0 ? added : c.getLong(3)) * 1000;
        if (!period.contains(date)) continue;
        Photo p = new Photo();
        p.uri = ContentUris.withAppendedId(collection, c.getLong(0));
        p.name = c.getString(1);
        p.size = c.getLong(2);
        p.date = date;
        p.width = c.getInt(5);
        p.height = c.getInt(6);
        int orientation = c.getInt(7);
        if (orientation == 90 || orientation == 270) {
          int w = p.width;
          p.width = p.height;
          p.height = w;
        }
        p.signature =
            "v2:"
                + c.getString(10)
                + ":"
                + added
                + ":"
                + c.getLong(3)
                + ":"
                + p.size
                + ":"
                + p.width
                + ":"
                + p.height
                + ":"
                + orientation
                + ":"
                + c.getLong(8);
        result.add(p);
      }
    }
    return result;
  }

  private List<String> snapshot(List<Photo> photos) {
    List<String> entries = new ArrayList<>(photos.size());
    for (Photo p : photos) entries.add(p.uri + ":" + p.signature + ":" + p.date);
    return entries;
  }

  private void stopScan() {
    if (stopping || regrouping) return;
    stopping = true;
    if (scanSignal != null) scanSignal.cancel();
    notice = getString(R.string.notice_stopping_scan);
    refresh();
  }

  private Bitmap readThumbnail(Photo photo, int side, CancellationSignal signal)
      throws java.io.IOException {
    if (!photo.changedSinceCache) {
      try {
        return getContentResolver().loadThumbnail(photo.uri, new Size(side, side), signal);
      } catch (java.io.IOException | IllegalArgumentException | SecurityException ignored) {
        // Some providers have no thumbnail for an otherwise readable source.
      }
    }
    if (signal != null) signal.throwIfCanceled();
    return ImageDecoder.decodeBitmap(
        ImageDecoder.createSource(getContentResolver(), photo.uri),
        (decoder, info, source) -> {
          decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
          int width = info.getSize().getWidth(), height = info.getSize().getHeight();
          int sample = Math.max(1, Math.max(width, height) / side);
          decoder.setTargetSampleSize(sample);
        });
  }

  private Similarity.Feature extractFeature(Photo photo, CancellationSignal signal)
      throws java.io.IOException {
    Bitmap thumbnail = readThumbnail(photo, 192, signal);
    Bitmap software = thumbnail, scaled = null, small = null;
    try {
      if (thumbnail.getConfig() == Bitmap.Config.HARDWARE)
        software = thumbnail.copy(Bitmap.Config.ARGB_8888, false);
      if (software == null) throw new java.io.IOException("Unable to read thumbnail pixels");
      scaled = Bitmap.createScaledBitmap(software, 192, 192, true);
      int[] pixels = new int[192 * 192];
      scaled.getPixels(pixels, 0, 192, 0, 0, 192, 192);
      double sharpness = Similarity.sharpness(pixels, 192, 192);
      small = Bitmap.createScaledBitmap(scaled, 32, 32, true);
      int[] tiny = new int[1024];
      small.getPixels(tiny, 0, 32, 0, 0, 32, 32);
      return Similarity.extract(tiny, sharpness);
    } finally {
      if (small != null && small != scaled) small.recycle();
      if (scaled != null && scaled != software) scaled.recycle();
      if (software != null && software != thumbnail) software.recycle();
      thumbnail.recycle();
    }
  }

  private final class FeatureTask {
    final CancellationSignal thumbnailSignal = new CancellationSignal();
    final Future<Similarity.Feature> future;

    FeatureTask(Photo photo) {
      future = scanReaders.submit(() -> extractFeature(photo, thumbnailSignal));
    }

    Similarity.Feature await(CancellationSignal scan) throws ExecutionException {
      while (true) {
        scan.throwIfCanceled();
        try {
          return future.get(75, TimeUnit.MILLISECONDS);
        } catch (TimeoutException ignored) {
          // Recheck cancellation even when a provider is slow to read a photo.
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
          throw new OperationCanceledException();
        }
      }
    }

    void cancel() {
      if (future.isDone()) return;
      future.cancel(true);
      thumbnailSignal.cancel();
    }
  }

  private FeatureTask readFeature(Photo photo) {
    try {
      photo.feature = cache.get(photo);
    } catch (android.database.sqlite.SQLiteException ignored) {
      // A cache failure should not prevent scanning a readable photo.
    }
    return photo.feature == null ? new FeatureTask(photo) : null;
  }

  private void startScan() {
    if (scanning || !hasAccess()) return;
    scanning = true;
    showingTrash = false;
    discardScan.set(false);
    clearScanResults();
    progress.setVisibility(View.VISIBLE);
    progress.setIndeterminate(true);
    ScanPeriod period = currentPeriod();
    int mode = level, granted = photoAccess();
    CancellationSignal signal = scanSignal = new CancellationSignal();
    notice = getString(R.string.notice_reading_photos);
    refresh();
    worker.execute(
        () -> {
          List<Photo> newFeatures = new ArrayList<>(64);
          try {
            List<Photo> all = Collections.emptyList();
            try {
              all = queryPhotos(period, signal);
            } catch (OperationCanceledException e) {
              if (!signal.isCanceled()) throw e;
            }
            List<Photo> ready = new ArrayList<>();
            int failed = analyzePhotos(all, ready, newFeatures, signal, granted);
            writeFeatures(newFeatures);
            if (!all.isEmpty() && !signal.isCanceled())
              ui(
                  () -> {
                    if (signal.isCanceled()) return;
                    progress.setIndeterminate(true);
                    status.setText(R.string.notice_finding_similar);
                  });
            List<Photo.Group> found = group(ready, mode);
            List<String> visible = granted == 1 ? snapshot(all) : null;
            ui(
                () -> {
                  finishScan();
                  if (discardScan.get() || granted != photoAccess()) {
                    notice = getString(R.string.notice_access_changed);
                  } else {
                    scanned.addAll(ready);
                    groups.addAll(found);
                    scanSnapshot = visible;
                    analyzedCount = ready.size();
                    skippedCount = failed;
                    stoppedResult = signal.isCanceled();
                    hasResults = results = true;
                    notice =
                        scanReport =
                            getString(
                                stoppedResult
                                    ? R.string.notice_scan_stopped
                                    : R.string.notice_scan_done,
                                ready.size());
                    if (failed > 0)
                      Toast.makeText(
                              this,
                              getString(R.string.toast_skipped_photos, failed),
                              Toast.LENGTH_SHORT)
                          .show();
                  }
                  refresh();
                });
          } catch (RuntimeException e) {
            ui(
                () -> {
                  finishScan();
                  notice =
                      getString(
                          discardScan.get()
                                  || e instanceof SecurityException
                                  || granted != photoAccess()
                              ? R.string.notice_access_changed
                              : R.string.notice_scan_failed);
                  refresh();
                });
          } finally {
            writeFeatures(newFeatures);
          }
        });
  }

  private int analyzePhotos(
      List<Photo> all,
      List<Photo> ready,
      List<Photo> newFeatures,
      CancellationSignal signal,
      int granted) {
    int failures = 0;
    int total = all.size();
    FeatureTask[] pending = new FeatureTask[SCAN_READERS];
    try {
      for (int i = 0; i < Math.min(total, SCAN_READERS); i++) {
        signal.throwIfCanceled();
        pending[i] = readFeature(all.get(i));
      }
      for (int i = 0; i < total; i++) {
        signal.throwIfCanceled();
        Photo p = all.get(i);
        int slot = i % SCAN_READERS;
        FeatureTask task = pending[slot];
        if (task != null) {
          try {
            p.feature = task.await(signal);
          } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof SecurityException && granted != photoAccess())
              throw (SecurityException) cause;
            if (!(cause instanceof java.io.IOException
                || cause instanceof IllegalArgumentException
                || cause instanceof SecurityException)) throw new IllegalStateException(cause);
          }
          if (p.feature != null) {
            newFeatures.add(p);
            if (newFeatures.size() == 64) writeFeatures(newFeatures);
          }
        }
        if (p.feature != null) ready.add(p);
        else failures++;
        int next = i + SCAN_READERS;
        pending[slot] = null;
        if (next < total && !signal.isCanceled()) pending[slot] = readFeature(all.get(next));
        if (i % 25 == 0 || i == total - 1) {
          int count = i + 1;
          ui(
              () -> {
                if (signal.isCanceled()) return;
                progress.setIndeterminate(false);
                progress.setMax(total);
                progress.setProgress(count);
                status.setText(getString(R.string.notice_scan_progress, count, total));
              });
        }
      }
    } catch (OperationCanceledException e) {
      if (!signal.isCanceled()) throw e;
    } finally {
      for (FeatureTask task : pending) if (task != null) task.cancel();
    }
    return failures;
  }

  private void writeFeatures(List<Photo> photos) {
    if (photos.isEmpty()) return;
    try {
      cache.putAll(photos);
    } catch (android.database.sqlite.SQLiteException ignored) {
      // The features are still available for this scan.
    } finally {
      photos.clear();
    }
  }

  private void finishScan() {
    scanSignal = null;
    scanning = stopping = regrouping = false;
    progress.setVisibility(View.GONE);
  }

  private List<Photo.Group> group(List<Photo> photos, int similarityLevel) {
    if (discardScan.get()) return Collections.emptyList();
    List<Photo> sorted = new ArrayList<>(photos);
    sorted.sort((a, b) -> Double.compare(b.quality(), a.quality()));
    Similarity.Index index = new Similarity.Index();
    TreeMap<Long, List<Integer>> byDate = similarityLevel == 2 ? new TreeMap<>() : null;
    List<Photo.Group> anchors = new ArrayList<>();
    int radius = similarityLevel == 0 ? 6 : similarityLevel == 1 ? 10 : 14;
    for (Photo p : sorted) {
      if (discardScan.get()) return Collections.emptyList();
      if (!Similarity.isInformative(p.feature)) continue;
      Photo.Group match = null;
      int closest = 65;
      for (int id : index.find(p.feature.hash, radius)) {
        if (discardScan.get()) return Collections.emptyList();
        Photo.Group g = anchors.get(id);
        Photo anchor = g.photos.get(0);
        int distance = Long.bitCount(anchor.feature.hash ^ p.feature.hash);
        if (distance < closest
            && Similarity.matches(
                anchor.feature, p.feature, anchor.aspect(), p.aspect(), similarityLevel)) {
          match = g;
          closest = distance;
        }
      }
      if (match == null && byDate != null && p.date > 0) {
        long from = p.date - Similarity.NEARBY_WINDOW_MS;
        long to = p.date + Similarity.NEARBY_WINDOW_MS;
        for (List<Integer> ids : byDate.subMap(from, true, to, true).values()) {
          for (int id : ids) {
            if (discardScan.get()) return Collections.emptyList();
            Photo.Group g = anchors.get(id);
            Photo anchor = g.photos.get(0);
            int distance = Long.bitCount(anchor.feature.hash ^ p.feature.hash);
            if (distance < closest
                && Similarity.matchesNearby(
                    anchor.feature, p.feature, anchor.aspect(), p.aspect(), anchor.date, p.date)) {
              match = g;
              closest = distance;
            }
          }
        }
      }
      if (match == null) {
        match = new Photo.Group();
        match.photos.add(p);
        int id = anchors.size();
        index.add(p.feature.hash, id);
        if (byDate != null && p.date > 0) {
          byDate.computeIfAbsent(p.date, k -> new ArrayList<>()).add(id);
        }
        anchors.add(match);
      } else match.photos.add(p);
    }
    List<Photo.Group> result = new ArrayList<>();
    for (Photo.Group g : anchors)
      if (g.photos.size() > 1) {
        g.recommend();
        result.add(g);
      }
    result.sort((a, b) -> Long.compare(b.photos.get(0).date, a.photos.get(0).date));
    return result;
  }

  private void regroup() {
    scanning = regrouping = true;
    discardScan.set(false);
    notice = getString(R.string.notice_regrouping);
    String previousNotice = scanReport;
    refresh();
    List<Photo> copy = new ArrayList<>(scanned);
    int mode = level;
    worker.execute(
        () -> {
          List<Photo.Group> result = group(copy, mode);
          ui(
              () -> {
                groups.clear();
                if (!discardScan.get()) groups.addAll(result);
                finishScan();
                if (!discardScan.get()) notice = previousNotice;
                refresh();
              });
        });
  }

  private static final class ResultScroll {
    final List<Uri> order;
    final int anchor, offset;

    ResultScroll(List<Uri> order, int anchor, int offset) {
      this.order = order;
      this.anchor = anchor;
      this.offset = offset;
    }
  }

  private ResultScroll rememberResultsScroll(Uri previewPhoto) {
    if (visiblePhotos.isEmpty()) return null;
    int first = list.getFirstVisiblePosition();
    List<Uri> order = new ArrayList<>(visiblePhotos.size());
    for (Photo photo : visiblePhotos) order.add(photo.uri);
    int anchor = previewPhoto == null ? -1 : order.indexOf(previewPhoto);
    if (anchor < 0) anchor = Math.min(first, order.size() - 1);
    View tile = list.getChildAt(anchor - first);
    int offset = tile == null ? 0 : tile.getTop() - list.getPaddingTop();
    return new ResultScroll(order, anchor, offset);
  }

  private void restoreResultsScroll() {
    ResultScroll saved = resultScroll;
    resultScroll = null;
    if (!results || saved == null || visiblePhotos.isEmpty()) return;
    Map<Uri, Integer> positions = new HashMap<>();
    for (int i = 0; i < visiblePhotos.size(); i++) positions.put(visiblePhotos.get(i).uri, i);
    for (int distance = 0; distance < saved.order.size(); distance++) {
      int next = saved.anchor + distance, previous = saved.anchor - distance;
      Integer position = next < saved.order.size() ? positions.get(saved.order.get(next)) : null;
      if (position == null && previous >= 0) position = positions.get(saved.order.get(previous));
      if (position != null) {
        list.restoreScrollPosition(position, saved.offset);
        return;
      }
    }
    list.restoreScrollPosition(Math.min(saved.anchor, visiblePhotos.size() - 1), saved.offset);
  }

  private void openQueue() {
    openQueueAt(null);
  }

  private void openQueueAt(Uri previewPhoto) {
    if (operating || scanning || reviewingQueue) return;
    returnToResults = results;
    resultScroll = returnToResults ? rememberResultsScroll(previewPhoto) : null;
    reviewingQueue = true;
    loadQueue();
  }

  private void toggleAllQueuedPhotos() {
    if (!reviewingQueue || operating || visiblePhotos.isEmpty()) return;
    boolean selectAll = !allQueuedPhotosSelected();
    queueSelection.clear();
    if (selectAll) for (Photo photo : visiblePhotos) queueSelection.add(photo.uri.toString());
    refresh();
  }

  private boolean allQueuedPhotosSelected() {
    for (Photo photo : visiblePhotos) {
      if (!queueSelection.contains(photo.uri.toString())) return false;
    }
    return !visiblePhotos.isEmpty();
  }

  private void loadQueue() {
    Set<String> queued = ReviewQueue.read(this);
    queueSelection.clear();
    queueSelection.addAll(queued);
    queuePhotos.clear();
    operating = true;
    refresh();
    worker.execute(
        () -> {
          List<Photo> found = new ArrayList<>();
          for (String key : queued) {
            Photo photo = readItem(Uri.parse(key));
            if (photo != null && photo.expires == 0) found.add(photo);
          }
          found.sort(Comparator.comparingLong((Photo photo) -> photo.date).reversed());
          ui(
              () -> {
                queuePhotos.addAll(found);
                operating = false;
                refresh();
              });
        });
  }

  private List<Uri> selection() {
    List<Uri> selected = new ArrayList<>();
    if (reviewingQueue) {
      for (Photo p : visiblePhotos)
        if (queueSelection.contains(p.uri.toString())) selected.add(p.uri);
      return selected;
    }
    if (showingTrash) {
      for (Photo p : trash) selected.add(p.uri);
      return selected;
    }
    for (Photo.Group g : groups) {
      for (Photo p : g.photos) if (g.pending.contains(p.uri.toString())) selected.add(p.uri);
    }
    return selected;
  }

  private void updateGridLayout(boolean compact) {
    if (compactPhotoGrid == compact) return;
    compactPhotoGrid = compact;
    int gap = dp(compact ? 3 : 6);
    int gutter = dp(compact ? 12 : 27);
    list.setNumColumns(compact ? 4 : 3);
    list.setHorizontalSpacing(gap);
    list.setVerticalSpacing(gap);
    list.setPadding(0, dp(10), gutter, dp(12));

    // Place the handle inside the existing right margin so photo margins stay equal.
    LinearLayout.LayoutParams bounds = (LinearLayout.LayoutParams) list.getLayoutParams();
    bounds.rightMargin = compact ? -gutter : 0;
    list.setLayoutParams(bounds);
  }

  private void refresh() {
    Set<String> queued = ReviewQueue.read(this);
    visiblePhotos.clear();
    photoGroups.clear();
    if (reviewingQueue) {
      for (Photo p : queuePhotos) if (queued.contains(p.uri.toString())) visiblePhotos.add(p);
    } else if (showingTrash) visiblePhotos.addAll(trash);
    else
      for (Photo.Group group : groups) {
        for (Photo photo : group.photos) {
          String key = photo.uri.toString();
          if (queued.contains(key)) group.pending.remove(key);
          else {
            visiblePhotos.add(photo);
            photoGroups.put(photo, group);
          }
        }
      }
    boolean viewing = results || showingTrash || reviewingQueue;
    updateGridLayout(viewing && !showingTrash);
    settingsScroll.setVisibility(viewing ? View.GONE : View.VISIBLE);
    String busyMessage =
        reviewingQueue && queuePhotos.isEmpty() && activeBatch.isEmpty()
            ? getString(R.string.busy_loading_queue)
            : notice;
    busyLabel.setText(busyMessage);
    busyLabel.setVisibility(
        viewing && operating && !busyMessage.isEmpty() ? View.VISIBLE : View.GONE);
    summary.setVisibility(scanning && !regrouping && !stopping ? View.VISIBLE : View.GONE);
    int granted = photoAccess();
    scope.setText(
        granted == 2
            ? R.string.scope_all_photos
            : granted == 1 ? R.string.scope_selected_photos : R.string.scope_need_permission);
    permissionButton.setVisibility(granted == 1 ? View.VISIBLE : View.GONE);
    permissionButton.setEnabled(!scanning);
    status.setVisibility(scanning || !notice.isEmpty() ? View.VISIBLE : View.GONE);
    resultHeader.setVisibility(viewing ? View.VISIBLE : View.GONE);
    list.setVisibility(viewing ? View.VISIBLE : View.GONE);
    queueBadge.update(queued.size());
    settingsQueueBadge.update(queued.size());
    queueBadge.setVisibility(reviewingQueue || showingTrash ? View.GONE : View.VISIBLE);
    selectAllQueue.setVisibility(
        reviewingQueue && !visiblePhotos.isEmpty() ? View.VISIBLE : View.GONE);
    selectAllQueue.setEnabled(!operating);
    if (reviewingQueue) {
      boolean allSelected = allQueuedPhotosSelected();
      String action =
          getString(
              allSelected ? R.string.cd_deselect_all_queue : R.string.cd_select_all_queue);
      selectAllQueue.setImageDrawable(
          ReviewUi.glyph(
              this,
              allSelected ? ReviewUi.Icon.CHECK : ReviewUi.Icon.OUTLINE_CIRCLE,
              allSelected ? GREEN : INK,
              24));
      selectAllQueue.setContentDescription(action);
      selectAllQueue.setTooltipText(action);
    }
    withdrawButton.setVisibility(reviewingQueue ? View.VISIBLE : View.GONE);
    lastResults.setVisibility(hasResults && !scanning ? View.VISIBLE : View.GONE);
    resultTitle.setText(
        reviewingQueue
            ? getString(R.string.title_queue, queued.size())
            : showingTrash
                ? getString(R.string.title_trash, trash.size())
                : getString(
                    stoppedResult ? R.string.title_results_stopped : R.string.title_results,
                    visiblePhotos.size(),
                    analyzedCount));
    emptyResults.setVisibility(
        viewing && !operating && visiblePhotos.isEmpty() ? View.VISIBLE : View.GONE);
    emptyResults.setText(
        reviewingQueue
            ? R.string.empty_queue
            : showingTrash
                ? R.string.empty_trash
                : analyzedCount > 0
                    ? (stoppedResult ? R.string.empty_similar_stopped : R.string.empty_similar)
                    : stoppedResult
                        ? R.string.empty_before_stop
                        : skippedCount > 0
                            ? R.string.empty_unreadable
                            : granted == 1 ? R.string.empty_no_selected : R.string.empty_no_photos);
    int count = showingTrash ? trash.size() : selection().size();
    summary.setText(
        showingTrash
            ? getString(R.string.title_trash, trash.size())
            : scanning
                ? getString(R.string.summary_scanning)
                : groups.isEmpty()
                    ? getString(
                        scanned.isEmpty()
                            ? R.string.summary_waiting
                            : R.string.summary_no_similar_try_loose)
                    : getString(R.string.summary_groups_selected, groups.size(), count));
    status.setText(notice);
    adapter.notifyDataSetChanged();
    cleanButton.setVisibility(
        viewing && (count > 0 || reviewingQueue || showingTrash) ? View.VISIBLE : View.GONE);
    cleanButton.setText(
        reviewingQueue
            ? getString(R.string.action_delete_count, count)
            : showingTrash
                ? getString(R.string.action_restore_count, count)
                : getString(R.string.action_move_to_queue_count, count));
    withdrawButton.setText(getString(R.string.action_withdraw_count, count));
    withdrawButton.setEnabled(!operating && count > 0);
    if (dangerStyle == null || dangerStyle != reviewingQueue) {
      dangerStyle = reviewingQueue;
      ReviewUi.style(
          cleanButton, reviewingQueue ? ReviewUi.Action.DANGER : ReviewUi.Action.PRIMARY);
    }
    cleanButton.setEnabled(!scanning && !operating && count > 0);

    scanButton.setText(
        regrouping
            ? R.string.action_regrouping
            : scanning
                ? R.string.action_stop_scan
                : hasResults ? R.string.action_rescan : R.string.action_start_scan);
    scanButton.setEnabled(!operating && !regrouping && !stopping);
    modeButton.setEnabled(!scanning && !operating && !showingTrash);
    periodButton.setEnabled(!scanning && !operating && !showingTrash);
    list.setEnabled(!operating);
  }

  private String size(long bytes) {
    return android.text.format.Formatter.formatShortFileSize(this, bytes);
  }

  private String date(long date) {
    return date == 0
        ? getString(R.string.date_unknown)
        : new SimpleDateFormat("yyyy.MM.dd HH:mm", Locale.getDefault()).format(new Date(date));
  }

  private String message(Exception e) {
    return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
  }

  private void submitSelection() {
    if (operating || scanning) return;
    List<Uri> selected = selection();
    if (selected.isEmpty()) return;
    if (reviewingQueue) {
      android.content.SharedPreferences prefs = getSharedPreferences("keep_one_prefs", MODE_PRIVATE);
      if (prefs.getBoolean("delete_warning_shown", false)) {
        beginOperation(selected, false);
        return;
      }
      int count = selected.size();
      new AlertDialog.Builder(this)
          .setTitle(getResources().getQuantityString(R.plurals.dialog_delete_title, count, count))
          .setMessage(R.string.dialog_delete_message)
          .setNegativeButton(R.string.dialog_delete_cancel, null)
          .setPositiveButton(
              R.string.dialog_delete_confirm,
              (d, w) -> {
                prefs.edit().putBoolean("delete_warning_shown", true).apply();
                beginOperation(selected, false);
              })
          .show();
    } else if (showingTrash) {
      beginOperation(selected, true);
    } else {
      Set<String> queue = ReviewQueue.read(this);
      for (Uri uri : selected) queue.add(uri.toString());
      ReviewQueue.write(this, queue);
      refresh();
    }
  }

  private void beginOperation(List<Uri> uris, boolean restore) {
    restoring = restore;
    operating = true;
    verifiedCount = 0;
    batches.clear();
    notice = getString(R.string.notice_checking_photos);
    refresh();
    worker.execute(
        () -> {
          List<Uri> verified = new ArrayList<>();
          for (Uri uri : uris) {
            Photo current = readItem(uri);
            if (current != null && ((current.expires > 0) == restore)) verified.add(uri);
          }
          ui(
              () -> {
                if (verified.size() != uris.size()) {
                  operating = false;
                  notice = getString(R.string.notice_photos_changed);
                  refresh();
                  Toast.makeText(this, notice, Toast.LENGTH_LONG).show();
                  return;
                }
                for (int i = 0; i < verified.size(); i += 200)
                  batches.add(
                      new ArrayList<>(verified.subList(i, Math.min(i + 200, verified.size()))));
                launchBatch();
              });
        });
  }

  private void launchBatch() {
    if (batches.isEmpty()) {
      finishOperation(
          getString(
              restoring ? R.string.operation_restored : R.string.operation_deleted,
              verifiedCount));
      return;
    }
    activeBatch = batches.removeFirst();
    submitBatch();
  }

  private void submitBatch() {
    notice = "";
    refresh();
    try {
      PendingIntent request =
          restoring
              ? MediaStore.createTrashRequest(getContentResolver(), activeBatch, false)
              : MediaStore.createDeleteRequest(getContentResolver(), activeBatch);
      startIntentSenderForResult(request.getIntentSender(), 20, null, 0, 0, 0);
    } catch (Exception e) {
      finishOperation(getString(R.string.operation_failed, message(e)));
    }
  }

  @Override
  protected void onActivityResult(int request, int result, Intent data) {
    super.onActivityResult(request, result, data);
    if (request == 30) {
      if (result == 32) {
        String photo = data == null ? null : data.getStringExtra("previewPhoto");
        openQueueAt(photo == null ? null : Uri.parse(photo));
        return;
      }
      refresh();
      if (result == RESULT_OK && data != null && data.getData() != null && showingTrash) {
        beginOperation(Collections.singletonList(data.getData()), true);
      }
      return;
    }
    if (request != 20) return;
    if (result != RESULT_OK) {
      finishOperation(getString(R.string.operation_cancelled, verifiedCount));
      return;
    }
    ArrayList<Uri> checked = new ArrayList<>(activeBatch);
    boolean restore = restoring;
    worker.execute(
        () -> {
          int confirmed = 0;
          Set<String> changed = new HashSet<>();
          for (Uri u : checked) {
            if (confirmedMediaChange(u, restore)) {
              confirmed++;
              changed.add(u.toString());
            }
          }
          int count = confirmed;
          ui(
              () -> {
                verifiedCount += count;
                activeBatch.clear();
                if (!restore) {
                  Set<String> queue = ReviewQueue.read(this);
                  queue.removeAll(changed);
                  ReviewQueue.write(this, queue);
                  queueSelection.removeAll(changed);
                  scanned.removeIf(p -> changed.contains(p.uri.toString()));
                  for (Photo.Group g : groups) {
                    g.photos.removeIf(p -> changed.contains(p.uri.toString()));
                    g.pending.removeAll(changed);
                    g.updateRecommendation();
                  }
                  groups.removeIf(g -> g.photos.size() < 2);
                }
                if (count != checked.size()) {
                  finishOperation(getString(R.string.operation_partial, verifiedCount));
                } else launchBatch();
              });
        });
  }

  private void finishOperation(String message) {
    operating = false;
    activeBatch.clear();
    batches.clear();
    notice = message;
    refresh();
    if (showingTrash) loadTrash();
    if (reviewingQueue && queuePhotos.isEmpty() && !ReviewQueue.read(this).isEmpty()) loadQueue();
    Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
  }

  private Cursor queryItem(Uri uri, String[] columns) {
    Bundle args = new Bundle();
    args.putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE);
    return getContentResolver().query(uri, columns, args, null);
  }

  private boolean confirmedMediaChange(Uri uri, boolean restore) {
    try (Cursor cursor = queryItem(uri, new String[] {"is_trashed"})) {
      if (cursor == null) return false;
      if (!cursor.moveToFirst()) return !restore;
      return (cursor.getInt(0) != 0) != restore;
    } catch (RuntimeException ignored) {
      return false;
    }
  }

  private Photo readItem(Uri uri) {
    try (Cursor c =
        queryItem(
            uri,
            new String[] {
              "_display_name", "_size", "datetaken", "is_trashed", "date_expires", "date_added"
            })) {
      if (c != null && c.moveToFirst()) {
        Photo p = new Photo();
        p.uri = uri;
        p.name = c.getString(0);
        p.size = c.getLong(1);
        p.date = c.getLong(2) > 0 ? c.getLong(2) : c.getLong(5) * 1000;
        p.expires = c.getInt(3) == 1 ? Math.max(1, c.getLong(4)) : 0;
        return p;
      }
    } catch (Exception ignored) {
    }
    return null;
  }

  private void loadTrash() {
    if (!hasAccess()) {
      requestScan();
      return;
    }
    operating = true;
    notice = getString(R.string.notice_checking_trash);
    refresh();
    Set<String> journal =
        new HashSet<>(getPreferences(0).getStringSet("trashJournal", Collections.emptySet()));
    worker.execute(
        () -> {
          List<Photo> found = new ArrayList<>();
          for (String s : journal) {
            Photo p = readItem(Uri.parse(s));
            if (p != null && p.expires > 0) found.add(p);
          }
          found.sort((a, b) -> Long.compare(b.date, a.date));
          ui(
              () -> {
                trash.clear();
                trash.addAll(found);
                showingTrash = true;
                operating = false;
                notice = getString(R.string.notice_trash_info);
                refresh();
              });
        });
  }

  private void thumbnail(ImageView view, Photo p) {
    String key = p.uri + ":" + p.signature;
    view.setTag(key);
    Bitmap hit = thumbnails.get(key);
    if (hit != null) {
      view.setImageBitmap(hit);
      return;
    }
    view.setImageDrawable(null);
    view.setBackgroundColor(ReviewUi.TINT);
    images.execute(
        () -> {
          try {
            Bitmap b =
                p.signature == null
                    ? getContentResolver().loadThumbnail(p.uri, new Size(360, 360), null)
                    : ImageDecoder.decodeBitmap(
                        ImageDecoder.createSource(getContentResolver(), p.uri),
                        (decoder, info, source) -> {
                          int w = info.getSize().getWidth(), h = info.getSize().getHeight();
                          double scale = Math.min(1, 360.0 / Math.max(w, h));
                          decoder.setTargetSize(
                              Math.max(1, (int) (w * scale)), Math.max(1, (int) (h * scale)));
                        });
            thumbnails.put(key, b);
            ui(
                () -> {
                  if (key.equals(view.getTag())) view.setImageBitmap(b);
                });
          } catch (Exception e) {
            ui(
                () -> {
                  if (key.equals(view.getTag()))
                    view.setImageResource(android.R.drawable.ic_menu_gallery);
                });
          }
        });
  }

  private void preview(Photo p) {
    preview(p, Collections.singletonList(p));
  }

  private void preview(Photo p, List<Photo> group) {
    if (operating) return;
    Intent intent = new Intent(this, PreviewActivity.class);
    if (showingTrash || reviewingQueue) intent.setData(p.uri);
    ArrayList<Uri> uris = new ArrayList<>();
    ArrayList<String> names = new ArrayList<>();
    ArrayList<String> details = new ArrayList<>();
    for (Photo photo : group) {
      uris.add(photo.uri);
      names.add(photo.name);
      details.add(date(photo.date) + " · " + size(photo.size));
    }
    java.io.File playlist = new java.io.File(getCacheDir(), "review-playlist");
    try (java.io.DataOutputStream output =
        new java.io.DataOutputStream(
            new java.io.BufferedOutputStream(new java.io.FileOutputStream(playlist)))) {
      output.writeInt(uris.size());
      for (int i = 0; i < uris.size(); i++) {
        output.writeUTF(uris.get(i).toString());
        output.writeUTF(names.get(i) == null ? "" : names.get(i));
        output.writeUTF(details.get(i));
        Boolean dynamic = group.get(i).dynamic;
        output.writeByte(dynamic == null ? -1 : dynamic ? 1 : 0);
      }
    } catch (java.io.IOException e) {
      Toast.makeText(this, R.string.toast_cannot_open_preview, Toast.LENGTH_SHORT).show();
      return;
    }
    intent.putExtra("playlist", true);
    intent.putExtra("playlistMotionTypes", true);
    intent.putExtra("queueEnabled", !showingTrash && !reviewingQueue);
    intent.putExtra("position", group.indexOf(p));
    if (showingTrash || reviewingQueue) intent.putExtra("name", p.name);
    intent.putExtra("restore", showingTrash);
    startActivityForResult(intent, 30);
  }

  private ImageView photoMark(
      FrameLayout tile, ReviewUi.Icon icon, String description, int gravity, int color) {
    ImageView mark = new ImageView(this);
    mark.setImageDrawable(ReviewUi.glyph(this, icon, color, 18));
    mark.setScaleType(ImageView.ScaleType.CENTER);
    mark.setContentDescription(description);
    FrameLayout.LayoutParams bounds = new FrameLayout.LayoutParams(dp(26), dp(26), gravity);
    bounds.setMargins(dp(5), dp(5), dp(5), dp(5));
    tile.addView(mark, bounds);
    return mark;
  }

  static Boolean probeMotion(android.content.ContentResolver resolver, android.net.Uri uri) {
    try {
      String mime = resolver.getType(uri);
      if ("image/gif".equals(mime) || "image/webp".equals(mime)) {
        boolean[] animated = {false};
        android.graphics.ImageDecoder.decodeDrawable(
            android.graphics.ImageDecoder.createSource(resolver, uri),
            (decoder, info, source) -> {
              animated[0] = info.isAnimated();
              decoder.setTargetSampleSize(8);
            });
        return animated[0];
      }
      if (!MotionPhoto.canContainClip(mime)) return false;
      ParcelFileDescriptor fd = resolver.openFileDescriptor(uri, "r");
      if (fd == null) return null;
      try (ParcelFileDescriptor.AutoCloseInputStream input =
          new ParcelFileDescriptor.AutoCloseInputStream(fd)) {
        return fd.getStatSize() > 0 ? MotionPhoto.find(input.getChannel()) != null : null;
      }
    } catch (java.io.IOException | RuntimeException ignored) {
      return null;
    }
  }

  private void detectMotion(Photo photo, View badge) {
    if (photo.dynamic != null) {
      badge.setVisibility(photo.dynamic ? View.VISIBLE : View.GONE);
      return;
    }
    images.execute(
        () -> {
          Boolean dynamic = probeMotion(getContentResolver(), photo.uri);
          ui(
              () -> {
                photo.dynamic = dynamic;
                badge.setVisibility(Boolean.TRUE.equals(dynamic) ? View.VISIBLE : View.GONE);
              });
        });
  }

  private final class GroupAdapter extends BaseAdapter {
    @Override
    public int getCount() {
      return visiblePhotos.size();
    }

    @Override
    public Photo getItem(int index) {
      return visiblePhotos.get(index);
    }

    @Override
    public long getItemId(int index) {
      return index;
    }

    @Override
    public View getView(int position, View recycled, ViewGroup parent) {
      Photo photo = getItem(position);
      String key = photo.uri.toString();
      FrameLayout tile = new FrameLayout(MainActivity.this);
      tile.setBackground(ReviewUi.surface(ReviewUi.TINT, compactPhotoGrid ? 0 : dp(8)));
      tile.setClipToOutline(true);
      int side =
          compactPhotoGrid
              ? list.getColumnWidth()
              : Math.max(dp(80), (list.getWidth() - list.getPaddingRight() - dp(12)) / 3);
      tile.setLayoutParams(new AbsListView.LayoutParams(-1, Math.max(1, side)));
      ImageView image = new ImageView(MainActivity.this);
      image.setContentDescription(photo.name == null ? getString(R.string.cd_photo) : photo.name);
      image.setScaleType(ImageView.ScaleType.CENTER_CROP);
      tile.addView(image, new FrameLayout.LayoutParams(-1, -1));
      thumbnail(image, photo);
      if (showingTrash) {
        image.setOnClickListener(v -> preview(photo));
        return tile;
      }
      Photo.Group group = photoGroups.get(photo);
      if (!reviewingQueue) {
        ImageView motion =
            photoMark(
                tile,
                ReviewUi.Icon.MOTION,
                getString(R.string.cd_motion_photo),
                Gravity.BOTTOM | Gravity.LEFT,
                Color.WHITE);
        motion.setVisibility(View.GONE);
        detectMotion(photo, motion);
      }
      boolean selected =
          reviewingQueue
              ? queueSelection.contains(key)
              : group != null && group.pending.contains(key);
      ImageButton toggle =
          ReviewUi.control(
              MainActivity.this,
              selected ? ReviewUi.Icon.CHECK : ReviewUi.Icon.CIRCLE,
              getString(selected ? R.string.cd_deselect_photo : R.string.cd_select_photo),
              selected ? GREEN : Color.WHITE);
      toggle.setSelected(selected);
      toggle.setBackground(ReviewUi.ripple(MainActivity.this, Color.TRANSPARENT, Color.WHITE, 24));
      toggle.setPadding(dp(12), 0, 0, dp(12));
      tile.addView(
          toggle, new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.TOP | Gravity.RIGHT));
      View.OnClickListener choose =
          v -> {
            if (operating) return;
            if (reviewingQueue) {
              if (!queueSelection.remove(key)) queueSelection.add(key);
            } else if (group != null) group.toggle(photo);
            refresh();
          };
      toggle.setOnClickListener(choose);
      image.setOnClickListener(reviewingQueue ? choose : v -> preview(photo, visiblePhotos));
      return tile;
    }
  }
}
