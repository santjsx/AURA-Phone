"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import {
  CheckIcon,
  CopyIcon,
  DownloadIcon,
  LineBrandMark,
} from "@/components/icons/LineSignatureIcons";
import { LINE_RELEASE } from "@/lib/release";

export function DownloadFooterSection() {
  const [copied, setCopied] = useState(false);
  const [nonAndroidHint, setNonAndroidHint] = useState(false);

  useEffect(() => {
    if (typeof navigator !== "undefined") {
      setNonAndroidHint(!/android/i.test(navigator.userAgent));
    }
  }, []);

  const copyChecksum = async () => {
    try {
      await navigator.clipboard.writeText(LINE_RELEASE.apkSha256);
      setCopied(true);
      window.setTimeout(() => setCopied(false), 2400);
    } catch {
      // Clipboard API unavailable in restricted contexts; value remains selectable.
    }
  };

  return (
    <footer className="vice-sunset-footer pt-20 sm:pt-24">
      <section
        id="download"
        aria-labelledby="download-heading"
        className="mx-auto max-w-6xl px-5 pb-16 sm:px-8 sm:pb-20"
      >
        <div className="grid gap-12 rounded-3xl border border-white/10 bg-[#201723]/90 p-6 sm:p-10 lg:grid-cols-[1.1fr_0.9fr] lg:gap-14">
          <div>
            <h2
              id="download-heading"
              className="text-balance text-3xl font-semibold tracking-tight text-[#F7EFF6] sm:text-4xl"
            >
              Download Line {`v${LINE_RELEASE.version}`}
            </h2>
            <p className="mt-3 max-w-[46ch] text-pretty text-base text-[#BDAABD]">
              Signed universal APK for {LINE_RELEASE.minAndroid} (API {LINE_RELEASE.minApi}) and higher, published on GitHub Releases.
            </p>

            {nonAndroidHint && (
              <p className="mt-4 rounded-2xl border border-[#FFD29C]/25 bg-[#141019]/75 px-4 py-3 text-sm text-[#FFD29C]">
                Browsing on desktop or non-Android? Download the APK here and transfer it to your Android device, or inspect the release notes on GitHub.
              </p>
            )}

            <div className="mt-7 flex flex-wrap items-center gap-4">
              <a
                href={LINE_RELEASE.apkDownloadUrl}
                className="inline-flex min-h-12 items-center gap-2.5 rounded-full bg-[#F7EFF6] px-6 py-3 text-base font-semibold text-[#141019] transition-transform duration-300 ease-[cubic-bezier(0.22,1,0.36,1)] hover:-translate-y-0.5 hover:bg-[#FFD29C] active:scale-[0.98]"
              >
                <DownloadIcon className="h-5 w-5" />
                <span>Download {LINE_RELEASE.apkName}</span>
              </a>

              <a
                href={LINE_RELEASE.releasesLatestUrl}
                target="_blank"
                rel="noopener noreferrer"
                className="inline-flex min-h-12 items-center px-2 text-sm font-medium text-[#BDAABD] underline decoration-white/25 underline-offset-4 transition-colors hover:text-[#F7EFF6]"
              >
                GitHub release
              </a>
            </div>

            <div className="mt-6 flex flex-wrap gap-x-6 gap-y-2 text-sm text-[#A997AF]">
              <span>Version {LINE_RELEASE.version} (build {LINE_RELEASE.versionCode})</span>
              <span>{LINE_RELEASE.apkSizeLabel} ({LINE_RELEASE.apkSizeBytes.toLocaleString("en-US")} bytes)</span>
              <span>{LINE_RELEASE.abi}</span>
            </div>

            <div className="mt-6 rounded-2xl border border-white/10 bg-[#141019] p-4">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <span className="text-xs font-semibold tracking-wider text-[#A997AF] uppercase">
                  APK SHA-256 Checksum
                </span>
                <button
                  type="button"
                  onClick={copyChecksum}
                  className="inline-flex min-h-9 items-center gap-1.5 rounded-lg border border-white/10 bg-[#201723] px-3 text-xs font-medium text-[#F7EFF6] transition-colors hover:border-[#FFD29C]/40"
                >
                  {copied ? (
                    <>
                      <CheckIcon className="h-3.5 w-3.5 text-[#79CBB4]" />
                      <span>Copied</span>
                    </>
                  ) : (
                    <>
                      <CopyIcon className="h-3.5 w-3.5 text-[#BDAABD]" />
                      <span>Copy checksum</span>
                    </>
                  )}
                </button>
              </div>
              <code className="mt-2 block break-all font-mono text-xs text-[#BDAABD]">
                {LINE_RELEASE.apkSha256}
              </code>
              <span className="sr-only" aria-live="polite">
                {copied ? "SHA-256 checksum copied to clipboard." : ""}
              </span>
            </div>
          </div>

          <ol className="space-y-5 border-t border-white/10 pt-8 lg:border-l lg:border-t-0 lg:pl-10 lg:pt-0">
            <li className="space-y-1">
              <p className="text-xs font-semibold tracking-wider text-[#FFD29C] uppercase">
                Step 1
              </p>
              <h3 className="text-base font-medium text-[#F7EFF6]">
                Download the signed APK
              </h3>
              <p className="text-sm leading-relaxed text-[#BDAABD]">
                Save <code className="text-[#F7EFF6]">{LINE_RELEASE.apkName}</code> directly from GitHub Releases and verify its SHA-256 hash if desired.
              </p>
            </li>
            <li className="space-y-1">
              <p className="text-xs font-semibold tracking-wider text-[#EB85B8] uppercase">
                Step 2
              </p>
              <h3 className="text-base font-medium text-[#F7EFF6]">
                Approve Android installation
              </h3>
              <p className="text-sm leading-relaxed text-[#BDAABD]">
                Open the downloaded APK from your file manager or browser notification and grant install permission for that source when prompted.
              </p>
            </li>
            <li className="space-y-1">
              <p className="text-xs font-semibold tracking-wider text-[#B5A0E8] uppercase">
                Step 3
              </p>
              <h3 className="text-base font-medium text-[#F7EFF6]">
                Set Line as default Phone app
              </h3>
              <p className="text-sm leading-relaxed text-[#BDAABD]">
                Launch Line, confirm Android&apos;s Phone role prompt, and allow Contacts, Call Log, and Phone permissions for native calling.
              </p>
            </li>
          </ol>
        </div>
      </section>

      <div className="mx-auto max-w-6xl border-t border-white/10 px-5 py-8 sm:px-8">
        <div className="flex flex-col items-start justify-between gap-6 sm:flex-row sm:items-center">
          <div className="flex items-center gap-3">
            <LineBrandMark className="h-6 w-6 rounded-md" />
            <span className="text-sm font-medium text-[#F7EFF6]">Line</span>
            <span className="text-sm text-[#A997AF]">·</span>
            <span className="text-sm text-[#A997AF]">Native Android Dialer</span>
          </div>

          <nav aria-label="Footer navigation" className="flex flex-wrap gap-x-4 gap-y-1 text-sm text-[#BDAABD]">
            <Link href="/privacy" className="inline-flex min-h-11 items-center px-2 hover:text-[#F7EFF6]">
              Privacy
            </Link>
            <a
              href={LINE_RELEASE.repoUrl}
              target="_blank"
              rel="noopener noreferrer"
              className="inline-flex min-h-11 items-center px-2 hover:text-[#F7EFF6]"
            >
              GitHub
            </a>
            <a
              href={LINE_RELEASE.releasesLatestUrl}
              target="_blank"
              rel="noopener noreferrer"
              className="inline-flex min-h-11 items-center px-2 hover:text-[#F7EFF6]"
            >
              Release Notes
            </a>
            <a
              href={LINE_RELEASE.noticesUrl}
              target="_blank"
              rel="noopener noreferrer"
              className="inline-flex min-h-11 items-center px-2 hover:text-[#F7EFF6]"
            >
              Notices
            </a>
          </nav>
        </div>
      </div>
    </footer>
  );
}
