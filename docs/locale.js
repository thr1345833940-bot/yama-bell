const nodes = Array.from(document.querySelectorAll("[data-key]"));
const images = Array.from(document.querySelectorAll("[data-alt-key]"));
const en = Object.fromEntries([
  ...nodes.map((node) => [node.dataset.key, node.textContent]),
  ...images.map((node) => [node.dataset.altKey, node.alt]),
]);
const strings = {
  en,
  zh: {
    platform: "Android 10+ · 预览版 0.1.0-alpha01",
    headline: "随步伐响起的山铃。",
    description: "走动时发声，也可定时响铃或播放旋律。在桌面直接控制铃声，离线查询已收录的熊活动报告。",
    download: "下载预览 APK",
    bell: "感应与音色",
    bellText: "五种原创音色与虚拟铃舌。启动前可点铃铛试听。",
    widget: "桌面快捷控制",
    widgetText: "直接启动、暂停或切换音色。放大小部件可调音量和临时休息。",
    reports: "离线熊出没报告",
    reportsText: "查看已收录样本、日期、官方来源和数据覆盖。",
    install: "安装预览版",
    installText: "从 Releases 下载 APK，在手机上打开。Android 可能要求允许来源应用安装 APK。",
    note: "铃声和历史记录是辅助工具。手机的声音传播取决于放置方式和周围环境。",
    source: "源码",
    privacy: "隐私",
    data: "数据项目",
    bellImage: "山铃主界面",
    reportImage: "山铃熊出没报告页面",
  },
  ja: {
    platform: "Android 10 以上 · プレビュー 0.1.0-alpha01",
    headline: "歩調に合わせて鳴る山鈴。",
    description: "動きやタイマーに合わせて鳴らし、メロディーも楽しめます。ホーム画面で操作し、クマの出没報告をオフラインで閲覧できます。",
    download: "プレビュー APK を入手",
    bell: "モーションと音色",
    bellText: "5種類のオリジナル音色。ベルを押すと試聴できます。",
    widget: "ホーム画面で操作",
    widgetText: "ウィジェットから再生、一時停止、音色変更。サイズを広げると音量調整や休憩も選べます。",
    reports: "クマの出没情報",
    reportsText: "収録された事例の日付、出典、対象範囲をオフラインで確認できます。",
    install: "プレビュー版のインストール",
    installText: "Releases から APK を取得して端末で開きます。ブラウザやファイル管理アプリ経由のインストールを許可する画面が出る場合があります。",
    note: "鈴の音と過去の報告は補助的な手段です。音の届く範囲は持ち方や周囲の環境で変わります。",
    source: "ソースコード",
    privacy: "プライバシー",
    data: "データプロジェクト",
    bellImage: "山鈴の操作画面",
    reportImage: "山鈴のクマ出没情報画面",
  },
};
function selectLanguage(language) {
  document.documentElement.lang = language === "zh" ? "zh-Hans" : language;
  for (const node of nodes) node.textContent = strings[language][node.dataset.key];
  for (const node of images) node.alt = strings[language][node.dataset.altKey];
  for (const button of document.querySelectorAll("[data-lang]")) {
    button.setAttribute("aria-pressed", String(button.dataset.lang === language));
  }
}
for (const button of document.querySelectorAll("[data-lang]")) {
  button.addEventListener("click", () => selectLanguage(button.dataset.lang));
}
const preferred = navigator.language.slice(0, 2).toLowerCase();
selectLanguage(preferred === "ja" || preferred === "zh" ? preferred : "en");
