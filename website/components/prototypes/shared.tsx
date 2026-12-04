"use client";

import Image from "next/image";
import type { ReactNode } from "react";
import { DownloadIcon } from "@/components/icons/LineSignatureIcons";
import { LINE_RELEASE } from "@/lib/release";

export function PrototypeCtaRow() {
  return (
    <div className="mt-7 flex flex-wrap items-center gap-4">
      <a
        href={LINE_RELEASE.apkDownloadUrl}
        className="inline-flex min-h-12 items-center gap-2.5 rounded-full bg-[#F7EFF6] px-6 py-3 text-sm font-semibold text-[#141019] transition-transform duration-300 ease-[cubic-bezier(0.22,1,0.36,1)] hover:-translate-y-0.5 active:scale-[0.98]"
      >
        <DownloadIcon className="h-4 w-4" />
        <span>Download for Android</span>
      </a>
      <a
        href={LINE_RELEASE.repoUrl}
        target="_blank"
        rel="noopener noreferrer"
        className="inline-flex min-h-12 items-center px-2 text-sm font-medium text-[#BDAABD] transition-colors duration-200 hover:text-[#F7EFF6]"
      >
        GitHub ({`v${LINE_RELEASE.version}`})
      </a>
    </div>
  );
}

export function PrototypePhoneFrame({
  src,
  alt,
  children,
  className = "",
}: {
  src?: string;
  alt?: string;
  children?: ReactNode;
  className?: string;
}) {
  return (
    <div
      className={`relative aspect-[9/20] w-[230px] overflow-hidden rounded-[2rem] border border-white/12 bg-[#201723] shadow-[0_28px_80px_-24px_rgba(0,0,0,0.85)] sm:w-[260px] ${className}`}
    >
      {src ? (
        <Image
          src={src}
          alt={alt ?? "Line screen preview"}
          width={540}
          height={1200}
          className="h-full w-full object-cover"
        />
      ) : (
        children
      )}
    </div>
  );
}
