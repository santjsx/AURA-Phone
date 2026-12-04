export interface ReleaseAssetInfo {
  version: string;
  versionCode: number;
  minAndroid: string;
  minApi: number;
  abi: string;
  apkName: string;
  apkSizeLabel: string;
  apkSizeBytes: number;
  apkSha256: string;
  siteUrl: string;
  repoUrl: string;
  releasesLatestUrl: string;
  apkDownloadUrl: string;
  noticesUrl: string;
}

export const LINE_RELEASE: ReleaseAssetInfo = {
  version: "1.0",
  versionCode: 33,
  minAndroid: "Android 10",
  minApi: 29,
  abi: "Universal APK",
  apkName: "Line-v1.0.apk",
  apkSizeLabel: "4.7 MB",
  apkSizeBytes: 4906438,
  apkSha256: "4d1859aca8c7d4d0ce573b522156b5f667fb05b51a97899fc6e8a2e53cf28ac8",
  siteUrl: "https://get-line.pages.dev",
  repoUrl: "https://github.com/santjsx/Line",
  releasesLatestUrl: "https://github.com/santjsx/Line/releases/tag/v1.0",
  apkDownloadUrl:
    "https://github.com/santjsx/Line/releases/download/v1.0/Line-v1.0.apk",
  noticesUrl:
    "https://github.com/santjsx/Line/blob/master/THIRD_PARTY_NOTICES.md",
};

export interface ProductScreen {
  id: string;
  label: string;
  title: string;
  caption: string;
  src: string;
  alt: string;
  width: number;
  height: number;
}

export const PRODUCT_SCREENS: ProductScreen[] = [
  {
    id: "recent",
    label: "Recents",
    title: "Grouped history without noise",
    caption:
      "Consecutive calls cluster neatly by day and caller, marked by restrained mint, lavender, and coral call-type signatures.",
    src: "/assets/screenshots/recent.webp",
    alt: "Line Recents screen showing grouped call logs and floating monochrome navigation",
    width: 540,
    height: 1200,
  },
  {
    id: "dialpad",
    label: "Keypad",
    title: "Fixed-geometry dialing & T9 search",
    caption:
      "Match names or numbers as you tap without layout shifts, then pick your preferred SIM right above the call button.",
    src: "/assets/screenshots/dialpad.webp",
    alt: "Line dialpad keypad with instant Unicode T9 contact suggestions above a 12-key grid",
    width: 540,
    height: 1200,
  },
  {
    id: "incoming",
    label: "Incoming",
    title: "Lock-screen safe hold and slide",
    caption:
      "Press and hold the handle to reveal Decline and Answer targets so pocket bumps never pick up or dismiss by accident.",
    src: "/assets/screenshots/incoming.webp",
    alt: "Line full-screen incoming call interface with press-and-hold answer handle",
    width: 540,
    height: 1200,
  },
  {
    id: "calling",
    label: "Calling",
    title: "Calm controls during every call",
    caption:
      "Adaptive surfaces keep speaker, mute, keypad, hold, and the anchored end-call control legible over any contact backdrop.",
    src: "/assets/screenshots/calling.webp",
    alt: "Line active call interface showing adaptive action dock and anchored hang-up control",
    width: 540,
    height: 1200,
  },
];
