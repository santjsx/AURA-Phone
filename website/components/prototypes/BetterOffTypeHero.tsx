"use client";

import { motion, useReducedMotion } from "framer-motion";
import { PRODUCT_SCREENS } from "@/lib/release";
import { PrototypeCtaRow, PrototypePhoneFrame } from "./shared";

const EASE: [number, number, number, number] = [0.22, 1, 0.36, 1];

/**
 * Reference C — Better Off Studio (Bold Monumental Wordmark + Masked Wipe)
 * Oversized optical Line wordmark occupies the top field while H1 + device share a baseline.
 */
export function BetterOffTypeHero() {
  const reducedMotion = useReducedMotion();

  return (
    <section
      aria-labelledby="proto-c-title"
      className="relative overflow-hidden border-b border-white/10 vice-sunset-wash px-5 pb-16 pt-10 sm:px-8 lg:pb-24"
    >
      <div className="mx-auto max-w-6xl">
        <div aria-hidden="true" className="relative select-none overflow-hidden pb-4">
          <p className="font-editorial text-[clamp(4.5rem,18vw,13rem)] font-normal leading-[0.86] tracking-[-0.04em] text-[#2C2231]">
            Line
          </p>
          <motion.p
            initial={reducedMotion ? false : { clipPath: "inset(0 100% 0 0)" }}
            animate={{ clipPath: "inset(0 0% 0 0)" }}
            transition={{ duration: 0.72, ease: EASE }}
            className="font-editorial pointer-events-none absolute inset-0 bg-gradient-to-r from-[#F7EFF6] via-[#FFD29C] to-[#EB85B8] bg-clip-text text-[clamp(4.5rem,18vw,13rem)] font-normal leading-[0.86] tracking-[-0.04em] text-transparent"
          >
            Line
          </motion.p>
        </div>

        <div className="relative z-10 mt-2 grid items-end gap-10 lg:grid-cols-[1.05fr_0.95fr]">
          <div>
            <h2 id="proto-c-title" className="text-3xl font-semibold tracking-tight text-[#F7EFF6] sm:text-5xl">
              Make every call personal.
            </h2>
            <p className="mt-4 max-w-lg text-base text-[#BDAABD] sm:text-lg">
              Better Off Studio variant: monumental Line typography with masked fill reveal anchored above crisp product controls.
            </p>
            <PrototypeCtaRow />
          </div>

          <div className="flex justify-center lg:-mt-28 lg:justify-end">
            <PrototypePhoneFrame src={PRODUCT_SCREENS[2].src} alt={PRODUCT_SCREENS[2].alt} />
          </div>
        </div>
      </div>
    </section>
  );
}
