import { SiteHeader } from "@/components/layout/SiteHeader";
import { HeroSection } from "@/components/hero/HeroSection";
import { ShowcaseSection } from "@/components/sections/ShowcaseSection";
import { ContactPostersSection } from "@/components/sections/ContactPostersSection";
import { CallingExperienceSection } from "@/components/sections/CallingExperienceSection";
import { EssentialsSection } from "@/components/sections/EssentialsSection";
import { DownloadFooterSection } from "@/components/sections/DownloadFooterSection";

export default function HomePage() {
  return (
    <>
      <a
        href="#main-content"
        className="sr-only focus:not-sr-only focus:fixed focus:left-4 focus:top-4 focus:z-50 focus:rounded-xl focus:bg-[#FFD29C] focus:px-4 focus:py-2 focus:text-sm focus:font-semibold focus:text-[#141019]"
      >
        Skip to content
      </a>

      <SiteHeader />

      <main id="main-content">
        <HeroSection />
        <ShowcaseSection />
        <ContactPostersSection />
        <CallingExperienceSection />
        <EssentialsSection />
      </main>

      <DownloadFooterSection />
    </>
  );
}
