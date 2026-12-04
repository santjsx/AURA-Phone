import type { Metadata } from "next";
import Link from "next/link";
import { SiteHeader } from "@/components/layout/SiteHeader";
import { LINE_RELEASE } from "@/lib/release";

export const metadata: Metadata = {
  title: "Privacy & Permissions",
  description:
    "How Line handles runtime Android permissions, on-device call screening, contact posters, and update checks.",
  alternates: {
    canonical: "/privacy",
  },
};

export default function PrivacyPage() {
  return (
    <>
      <SiteHeader isSubpage />

      <main className="mx-auto max-w-3xl px-5 py-16 sm:px-8 sm:py-24">
        <h1 className="text-3xl font-semibold tracking-tight text-[#F7EFF6] sm:text-4xl">
          Privacy &amp; Permissions
        </h1>
        <p className="mt-4 text-base leading-relaxed text-[#BDAABD]">
          Line is a native Android dialer built directly on system telephony and contacts providers without user accounts or third-party analytics.
        </p>

        <section className="mt-10 border-t border-white/10 pt-8">
          <h2 className="text-xl font-medium text-[#F7EFF6]">Device Data</h2>
          <ul className="mt-4 space-y-3 text-sm leading-relaxed text-[#BDAABD]">
            <li>
              <strong className="font-medium text-[#F7EFF6]">Call history and contacts</strong> are queried from Android&apos;s{" "}
              <code className="text-[#F7EFF6]">CallLog.Calls</code> and{" "}
              <code className="text-[#F7EFF6]">ContactsContract</code> providers after you grant permissions. Data remains on your device.
            </li>
            <li>
              <strong className="font-medium text-[#F7EFF6]">Contact posters, preferences, reminders, and blocklists</strong> are stored locally. Blocked numbers sync with Android&apos;s{" "}
              <code className="text-[#F7EFF6]">BlockedNumberContract</code> when supported by the system.
            </li>
            <li>
              <strong className="font-medium text-[#F7EFF6]">On-device call screening</strong> evaluates trusted contacts, blocked numbers, and local rules without transmitting numbers to external spam servers by default.
            </li>
          </ul>
        </section>

        <section className="mt-10 border-t border-white/10 pt-8">
          <h2 className="text-xl font-medium text-[#F7EFF6]">Network Activity</h2>
          <p className="mt-3 text-sm leading-relaxed text-[#BDAABD]">
            When you check for updates inside Settings, Line queries{" "}
            <code className="text-[#F7EFF6]">api.github.com/repos/santjsx/Line/releases/latest</code> over HTTPS and verifies SHA-256 and package signing digests before installing a release APK. No call logs or contacts leave your device.
          </p>
        </section>

        <section className="mt-10 border-t border-white/10 pt-8">
          <h2 className="text-xl font-medium text-[#F7EFF6]">Third-Party Notices</h2>
          <p className="mt-3 text-sm leading-relaxed text-[#BDAABD]">
            Permissive open-source dependencies and font licenses are listed in{" "}
            <a
              href={LINE_RELEASE.noticesUrl}
              target="_blank"
              rel="noopener noreferrer"
              className="text-[#F7EFF6] underline decoration-[#FFD29C]/60 underline-offset-4"
            >
              THIRD_PARTY_NOTICES.md
            </a>
            .
          </p>
        </section>

        <div className="mt-12 border-t border-white/10 pt-6">
          <Link href="/" className="text-sm font-medium text-[#FFD29C] hover:underline">
            Return to Line overview
          </Link>
        </div>
      </main>
    </>
  );
}
