"use client";

import Image from "next/image";
import { useEffect, useRef, useState } from "react";
import { motion, useReducedMotion } from "framer-motion";
import { CloseIcon } from "@/components/icons/LineSignatureIcons";

const EASE: [number, number, number, number] = [0.22, 1, 0.36, 1];

interface ShowcaseItem {
  id: string;
  title: string;
  subtitle: string;
  src: string;
  alt: string;
  width: number;
  height: number;
  expandReveal?: boolean;
  offsetClass?: string;
}

const ITEMS: ShowcaseItem[] = [
  {
    id: "recent",
    title: "Grouped call history",
    subtitle:
      "Consecutive calls combine by day and contact with clear mint, lavender, and coral signatures.",
    src: "/assets/screenshots/recent.webp",
    alt: "Line Recents screen with grouped call history and calm floating navigation",
    width: 540,
    height: 1200,
    offsetClass: "md:mt-10",
  },
  {
    id: "dialpad",
    title: "Fixed-geometry T9 keypad",
    subtitle:
      "Type numbers or letters without the 12-key grid shifting, with instant SIM selection right beside the call bar.",
    src: "/assets/screenshots/dialpad-t9.webp",
    alt: "Line dialpad keypad showing live Maya Lin T9 contact match above fixed keypad",
    width: 540,
    height: 1200,
    expandReveal: true,
    offsetClass: "",
  },
  {
    id: "contacts",
    title: "Favorites & A–Z scrubber",
    subtitle:
      "Pin close people on the Favorites shelf and scrub straight down your contact index.",
    src: "/assets/screenshots/contacts.webp",
    alt: "Line Contacts view showing starred Favorites card strip and alphabetical scrubber",
    width: 540,
    height: 1200,
    offsetClass: "md:mt-16",
  },
];

export function ShowcaseSection() {
  const reducedMotion = useReducedMotion();
  const [active, setActive] = useState<ShowcaseItem | null>(null);
  const dialogRef = useRef<HTMLDialogElement | null>(null);
  const lastTriggerRef = useRef<HTMLButtonElement | null>(null);

  useEffect(() => {
    const dialog = dialogRef.current;
    if (!dialog) return;

    if (active && !dialog.open) {
      dialog.showModal();
    } else if (!active && dialog.open) {
      dialog.close();
    }
  }, [active]);

  const closeModal = () => {
    setActive(null);
    window.requestAnimationFrame(() => lastTriggerRef.current?.focus());
  };

  return (
    <section
      id="showcase"
      aria-labelledby="showcase-heading"
      className="border-b border-white/10 bg-[#141019] py-20 sm:py-28"
    >
      <div className="mx-auto max-w-6xl px-5 sm:px-8">
        <div className="grid gap-6 md:grid-cols-[1fr_1fr] md:items-end">
          <h2
            id="showcase-heading"
            className="text-balance text-3xl font-semibold tracking-tight text-[#F7EFF6] sm:text-4xl lg:text-5xl"
          >
            Built around real calls.
          </h2>
          <p className="max-w-[46ch] text-pretty text-base text-[#BDAABD]">
            Everyday screens remain quiet, legible, and uncluttered, reserving expressive artwork and typography for live conversations.
          </p>
        </div>

        <div className="mt-14 grid gap-10 md:grid-cols-3 md:gap-8">
          {ITEMS.map((item) => {
            const mediaContent = (
              <button
                type="button"
                onClick={(e) => {
                  lastTriggerRef.current = e.currentTarget;
                  setActive(item);
                }}
                aria-label={`Inspect ${item.title} screenshot`}
                className="group block w-full cursor-zoom-in overflow-hidden rounded-[2rem] border border-white/12 bg-[#201723] text-left transition-colors duration-300 hover:border-[#FFD29C]/40"
              >
                <Image
                  src={item.src}
                  alt={item.alt}
                  width={item.width}
                  height={item.height}
                  className="aspect-[9/20] h-auto w-full object-cover transition-transform duration-500 ease-[cubic-bezier(0.22,1,0.36,1)] group-hover:scale-[1.015]"
                />
              </button>
            );

            return (
              <figure key={item.id} className={item.offsetClass}>
                {item.expandReveal && !reducedMotion ? (
                  <motion.div
                    initial={{ clipPath: "inset(16% 14% 16% 14% round 2rem)", scale: 0.96 }}
                    whileInView={{ clipPath: "inset(0% 0% 0% 0% round 2rem)", scale: 1 }}
                    viewport={{ once: true, amount: 0.25 }}
                    transition={{ duration: 0.72, ease: EASE }}
                  >
                    {mediaContent}
                  </motion.div>
                ) : (
                  mediaContent
                )}

                <figcaption className="mt-4">
                  <h3 className="text-lg font-medium tracking-tight text-[#F7EFF6]">
                    {item.title}
                  </h3>
                  <p className="mt-1 text-sm leading-relaxed text-[#BDAABD]">
                    {item.subtitle}
                  </p>
                </figcaption>
              </figure>
            );
          })}
        </div>
      </div>

      <dialog
        ref={dialogRef}
        onCancel={(e) => {
          e.preventDefault();
          closeModal();
        }}
        onClick={(e) => {
          if (e.target === dialogRef.current) closeModal();
        }}
        aria-labelledby="lightbox-heading"
        className="m-auto w-[min(92vw,420px)] rounded-3xl border border-white/15 bg-[#141019] p-4 text-[#F7EFF6] backdrop:bg-[#09070C]/85 backdrop:backdrop-blur-md"
      >
        {active && (
          <div>
            <div className="mb-3 flex items-center justify-between gap-3">
              <h3 id="lightbox-heading" className="text-base font-medium text-[#F7EFF6]">
                {active.title}
              </h3>
              <button
                type="button"
                onClick={closeModal}
                aria-label="Close preview"
                className="inline-flex h-10 w-10 items-center justify-center rounded-full border border-white/12 bg-[#201723] text-[#F7EFF6] hover:border-[#FFD29C]/40"
              >
                <CloseIcon className="h-4 w-4" />
              </button>
            </div>
            <Image
              src={active.src}
              alt={active.alt}
              width={active.width}
              height={active.height}
              className="aspect-[9/20] h-auto max-h-[76dvh] w-full rounded-2xl bg-[#201723] object-contain"
            />
          </div>
        )}
      </dialog>
    </section>
  );
}
