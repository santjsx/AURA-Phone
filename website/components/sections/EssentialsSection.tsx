import {
  KeypadIcon,
  PosterIcon,
  ShieldVerifiedIcon,
  SimIcon,
} from "@/components/icons/LineSignatureIcons";

const ESSENTIALS = [
  {
    icon: PosterIcon,
    tint: "text-[#EB85B8]",
    title: "Custom contact posters",
    detail:
      "Design photo or gradient call screens per contact with built-in WCAG contrast checks so incoming and active controls always stay legible.",
  },
  {
    icon: SimIcon,
    tint: "text-[#FFD29C]",
    title: "Dual-SIM routing and carrier clarity",
    detail:
      "Pick your active line directly from the keypad, assign preferred SIMs per contact, and recognize supported carriers at a glance.",
  },
  {
    icon: KeypadIcon,
    tint: "text-[#B5A0E8]",
    title: "Fast Unicode T9 and favorites",
    detail:
      "Jump straight to frequent callers with favorites cards, scrub A–Z contacts smoothly, and dial from a 12-key pad engineered against key shifts.",
  },
  {
    icon: ShieldVerifiedIcon,
    tint: "text-[#79CBB4]",
    title: "On-device call screening",
    detail:
      "Filter unwanted callers locally using trusted contact lists, custom rules, and Android's system blocklist without sending numbers to remote servers.",
  },
];

export function EssentialsSection() {
  return (
    <section
      id="essentials"
      aria-labelledby="essentials-heading"
      className="border-b border-white/10 bg-[#141019] py-20 sm:py-24"
    >
      <div className="mx-auto max-w-6xl px-5 sm:px-8">
        <div className="grid gap-10 lg:grid-cols-[0.85fr_1.15fr] lg:gap-16">
          <div>
            <h2
              id="essentials-heading"
              className="text-balance text-3xl font-semibold tracking-tight text-[#F7EFF6] sm:text-4xl"
            >
              Built on native Android telecom.
            </h2>
            <p className="mt-4 max-w-[42ch] text-pretty text-base text-[#BDAABD]">
              Quiet dark utility when you need to find a person fast. No user accounts, no feed clutter, and no third-party telemetry.
            </p>
          </div>

          <ul className="divide-y divide-white/10 border-y border-white/10">
            {ESSENTIALS.map((item) => {
              const Icon = item.icon;
              return (
                <li
                  key={item.title}
                  className="grid gap-3 py-6 sm:grid-cols-[2.25rem_1fr] sm:items-start sm:gap-5"
                >
                  <span
                    className={`inline-flex h-9 w-9 items-center justify-center rounded-xl border border-white/10 bg-[#201723] ${item.tint}`}
                  >
                    <Icon className="h-5 w-5" />
                  </span>
                  <div>
                    <h3 className="text-lg font-medium tracking-tight text-[#F7EFF6]">
                      {item.title}
                    </h3>
                    <p className="mt-1.5 max-w-[54ch] text-sm leading-relaxed text-[#BDAABD]">
                      {item.detail}
                    </p>
                  </div>
                </li>
              );
            })}
          </ul>
        </div>
      </div>
    </section>
  );
}
