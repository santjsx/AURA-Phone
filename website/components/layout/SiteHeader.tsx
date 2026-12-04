import Link from "next/link";
import { LineBrandMark } from "@/components/icons/LineSignatureIcons";
import { LINE_RELEASE } from "@/lib/release";

export function SiteHeader({ isSubpage = false }: { isSubpage?: boolean }) {
  const featuresHref = isSubpage ? "/#essentials" : "#essentials";
  const downloadHref = isSubpage ? "/#download" : "#download";

  return (
    <header className="sticky top-0 z-40 border-b border-white/10 bg-[#141019]/85 backdrop-blur-md">
      <div className="mx-auto flex h-16 max-w-6xl items-center justify-between gap-4 px-5 sm:px-8">
        <Link
          href={isSubpage ? "/" : "#top"}
          className="inline-flex min-h-11 items-center gap-2.5 text-[#F7EFF6]"
        >
          <LineBrandMark className="h-7 w-7 rounded-lg" />
          <span className="text-base font-semibold tracking-tight">Line</span>
        </Link>

        <nav aria-label="Primary navigation" className="flex items-center gap-4 sm:gap-7">
          <Link
            href={featuresHref}
            className="hidden min-h-11 items-center text-sm font-medium text-[#BDAABD] transition-colors duration-200 hover:text-[#F7EFF6] sm:inline-flex"
          >
            Features
          </Link>
          <a
            href={LINE_RELEASE.repoUrl}
            target="_blank"
            rel="noopener noreferrer"
            className="inline-flex min-h-11 items-center text-sm font-medium text-[#BDAABD] transition-colors duration-200 hover:text-[#F7EFF6]"
          >
            GitHub
          </a>
          <Link
            href={downloadHref}
            className="inline-flex min-h-10 items-center rounded-full border border-white/15 bg-[#201723] px-4 text-sm font-semibold text-[#F7EFF6] transition-colors duration-200 hover:border-[#FFD29C]/50 hover:bg-[#2C2231]"
          >
            Download
          </Link>
        </nav>
      </div>
    </header>
  );
}
