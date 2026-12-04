import { TelhaLogoHero } from "@/components/prototypes/TelhaLogoHero";
import { IcomatMinimalHero } from "@/components/prototypes/IcomatMinimalHero";
import { BetterOffTypeHero } from "@/components/prototypes/BetterOffTypeHero";
import { LassieShrinkHero } from "@/components/prototypes/LassieShrinkHero";
import { CominviExpandHero } from "@/components/prototypes/CominviExpandHero";
import { OrchidVideoHero } from "@/components/prototypes/OrchidVideoHero";
import { UnitedCircularHero } from "@/components/prototypes/UnitedCircularHero";

const LABELS = [
  { id: "var-a", tag: "A", title: "Telha Clarke — Animated Logo Reveal" },
  { id: "var-b", tag: "B", title: "ICOMAT — Minimal Hero Reveal (~0.8s)" },
  { id: "var-c", tag: "C", title: "Better Off Studio — Bold Wordmark Wipe" },
  { id: "var-d", tag: "D", title: "Lassie — Bounded Shrinking Hero" },
  { id: "var-e", tag: "E", title: "COMINVI — Expanding Window Reveal" },
  { id: "var-f", tag: "F", title: "Orchid — Geometric Footage Mask" },
  { id: "var-g", tag: "G", title: "United Carriers — Circular Poster Reveal" },
];

export default function PrototypeCatalogPage() {
  return (
    <div className="min-h-[100dvh] bg-[#141019] text-[#F7EFF6]">
      <nav
        aria-label="Prototype variants"
        className="sticky top-0 z-40 border-b border-white/10 bg-[#141019]/90 px-4 py-3 backdrop-blur-md"
      >
        <div className="mx-auto flex max-w-6xl flex-wrap items-center justify-between gap-3">
          <span className="text-xs font-semibold tracking-widest text-[#FFD29C] uppercase">
            Line Hero Prototypes (Dev Only)
          </span>
          <div className="flex flex-wrap gap-2">
            {LABELS.map((item) => (
              <a
                key={item.id}
                href={`#${item.id}`}
                className="rounded-md border border-white/10 bg-[#201723] px-2.5 py-1 text-xs font-medium text-[#BDAABD] hover:text-[#F7EFF6]"
              >
                {item.tag}
              </a>
            ))}
          </div>
        </div>
      </nav>

      <div id="var-a">
        <div className="bg-[#201723] px-5 py-2 text-xs font-medium text-[#FFD29C]">{LABELS[0].title}</div>
        <TelhaLogoHero />
      </div>
      <div id="var-b">
        <div className="bg-[#201723] px-5 py-2 text-xs font-medium text-[#FFD29C]">{LABELS[1].title}</div>
        <IcomatMinimalHero />
      </div>
      <div id="var-c">
        <div className="bg-[#201723] px-5 py-2 text-xs font-medium text-[#FFD29C]">{LABELS[2].title}</div>
        <BetterOffTypeHero />
      </div>
      <div id="var-d">
        <div className="bg-[#201723] px-5 py-2 text-xs font-medium text-[#FFD29C]">{LABELS[3].title}</div>
        <LassieShrinkHero />
      </div>
      <div id="var-e">
        <div className="bg-[#201723] px-5 py-2 text-xs font-medium text-[#FFD29C]">{LABELS[4].title}</div>
        <CominviExpandHero />
      </div>
      <div id="var-f">
        <div className="bg-[#201723] px-5 py-2 text-xs font-medium text-[#FFD29C]">{LABELS[5].title}</div>
        <OrchidVideoHero />
      </div>
      <div id="var-g">
        <div className="bg-[#201723] px-5 py-2 text-xs font-medium text-[#FFD29C]">{LABELS[6].title}</div>
        <UnitedCircularHero />
      </div>
    </div>
  );
}
