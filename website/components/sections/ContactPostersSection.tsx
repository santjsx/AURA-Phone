"use client";

import { useState } from "react";
import { AnimatePresence, motion, useReducedMotion } from "framer-motion";

const EASE: [number, number, number, number] = [0.22, 1, 0.36, 1];

interface PosterView {
  id: string;
  label: string;
  title: string;
  description: string;
  src: string;
  alt: string;
}

const POSTER_VIEWS: PosterView[] = [
  {
    id: "incoming",
    label: "Incoming",
    title: "Full-bleed arrival without pocket slips",
    description:
      "A contact's Sunset Dusk poster fills the lock screen behind Line's press-and-hold handle so incoming calls look intentional without accidental taps.",
    src: "/assets/screenshots/poster-incoming.webp",
    alt: "Line incoming call screen showing Maya Lin Sunset Dusk contact poster and hold handle",
  },
  {
    id: "calling",
    label: "Active call",
    title: "Controls tuned to every palette",
    description:
      "Action chips and typography adapt contrast automatically against bright photos or soft twilight gradients so speaker, mute, and end-call stay clear.",
    src: "/assets/screenshots/poster-calling.webp",
    alt: "Line active call screen for Maya Lin with adaptive call controls over contact poster",
  },
  {
    id: "monogram",
    label: "Monogram default",
    title: "Calm default when no poster is set",
    description:
      "Contacts without a custom poster fall back cleanly to a subtle twilight plum backdrop and letterforms that adapt contrast automatically.",
    src: "/assets/screenshots/calling.webp",
    alt: "Line active call screen for Alice Bennett showing monogram avatar on dark plum canvas",
  },
];

/**
 * Contact Posters Section — Reference G (United Carriers)
 * Uses a circular aperture reveal once as it enters view, echoing a contact avatar
 * opening into a full-screen Contact Poster.
 */
export function ContactPostersSection() {
  const reducedMotion = useReducedMotion();
  const [selectedId, setSelectedId] = useState<string>("incoming");
  const current =
    POSTER_VIEWS.find((v) => v.id === selectedId) ?? POSTER_VIEWS[0];

  return (
    <section
      id="posters"
      aria-labelledby="posters-heading"
      className="border-b border-white/10 bg-[#18121E] py-20 sm:py-28"
    >
      <div className="mx-auto grid max-w-6xl items-center gap-12 px-5 sm:px-8 lg:grid-cols-[0.95fr_1.05fr] lg:gap-16">
        {/* Circular Reveal Stage */}
        <div className="flex justify-center lg:order-2 lg:justify-end">
          <motion.div
            initial={
              reducedMotion
                ? false
                : { clipPath: "circle(24% at 50% 42%)", opacity: 0.94 }
            }
            whileInView={{ clipPath: "circle(88% at 50% 50%)", opacity: 1 }}
            viewport={{ once: true, amount: 0.15 }}
            transition={{ duration: 0.62, ease: EASE }}
            className="w-[248px] overflow-hidden rounded-[2.25rem] border border-white/15 bg-[#201723] shadow-[0_30px_90px_-24px_rgba(0,0,0,0.88)] sm:w-[276px]"
          >
            <AnimatePresence mode="wait" initial={false}>
              <motion.img
                key={current.id}
                src={current.src}
                alt={current.alt}
                width={540}
                height={1200}
                decoding="async"
                initial={reducedMotion ? false : { opacity: 0.5, scale: 1.02 }}
                animate={{ opacity: 1, scale: 1 }}
                exit={reducedMotion ? undefined : { opacity: 0.5 }}
                transition={{ duration: 0.35, ease: EASE }}
                className="aspect-[9/20] h-auto w-full object-cover"
              />
            </AnimatePresence>
          </motion.div>
        </div>

        {/* Copy & State Switcher */}
        <div className="lg:order-1">
          <h2
            id="posters-heading"
            className="font-editorial text-balance text-3xl font-normal tracking-tight text-[#F7EFF6] sm:text-5xl"
          >
            Every caller arrives with character.
          </h2>
          <p className="mt-4 max-w-[46ch] text-pretty text-base text-[#BDAABD]">
            Customize fullscreen Contact Posters right inside Line using photos, position presets, and contrast-checked gradients.
          </p>

          <div
            role="tablist"
            aria-label="Contact poster states"
            className="mt-7 inline-flex flex-wrap gap-1.5 rounded-2xl border border-white/10 bg-[#141019] p-1.5"
          >
            {POSTER_VIEWS.map((view) => {
              const active = view.id === current.id;
              return (
                <button
                  key={view.id}
                  type="button"
                  role="tab"
                  aria-selected={active}
                  onClick={() => setSelectedId(view.id)}
                  className={`relative min-h-10 rounded-xl px-4 text-sm font-medium transition-colors duration-200 ${
                    active ? "text-[#141019]" : "text-[#BDAABD] hover:text-[#F7EFF6]"
                  }`}
                >
                  {active && (
                    <motion.span
                      layoutId="poster-tab-pill"
                      transition={{ duration: 0.32, ease: EASE }}
                      className="absolute inset-0 rounded-xl bg-[#FFD29C]"
                    />
                  )}
                  <span className="relative z-10">{view.label}</span>
                </button>
              );
            })}
          </div>

          <div className="mt-6 border-t border-white/10 pt-5">
            <h3 className="text-lg font-medium text-[#F7EFF6]">{current.title}</h3>
            <p className="mt-1.5 max-w-[46ch] text-sm leading-relaxed text-[#BDAABD]">
              {current.description}
            </p>
          </div>
        </div>
      </div>
    </section>
  );
}
