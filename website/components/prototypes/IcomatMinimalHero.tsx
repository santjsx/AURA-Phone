"use client";

import { motion, useReducedMotion } from "framer-motion";
import { PRODUCT_SCREENS } from "@/lib/release";
import { LineBrandMark } from "@/components/icons/LineSignatureIcons";
import { PrototypeCtaRow, PrototypePhoneFrame } from "./shared";

const EASE: [number, number, number, number] = [0.22, 1, 0.36, 1];

/**
 * Reference B — ICOMAT (Minimal ~0.8s Hero Reveal)
 * Fast, unblocking choreography finishing within ~850ms with small translate offsets.
 */
export function IcomatMinimalHero() {
  const reducedMotion = useReducedMotion();

  return (
    <section
      aria-labelledby="proto-b-title"
      className="relative border-b border-white/10 bg-[#141019] px-5 py-14 sm:px-8 lg:py-20"
    >
      <div className="mx-auto grid max-w-6xl items-center gap-12 lg:grid-cols-[1.1fr_0.9fr]">
        <div>
          <motion.div
            initial={reducedMotion ? false : { opacity: 0, y: 8 }}
            animate={{ opacity: 1, y: 0 }}
            transition={{ duration: 0.24, ease: EASE }}
            className="mb-6 flex items-center gap-3"
          >
            <LineBrandMark className="h-9 w-9 rounded-xl border border-white/10" />
            <span className="text-sm font-medium tracking-wide text-[#BDAABD]">Line 1.0</span>
          </motion.div>

          <motion.h2
            id="proto-b-title"
            initial={reducedMotion ? false : { opacity: 0, y: 12 }}
            animate={{ opacity: 1, y: 0 }}
            transition={{ duration: 0.45, delay: 0.14, ease: EASE }}
            className="text-4xl font-semibold tracking-tight text-[#F7EFF6] sm:text-6xl sm:leading-[1.04]"
          >
            Make every call personal.
          </motion.h2>

          <motion.p
            initial={reducedMotion ? false : { opacity: 0, y: 10 }}
            animate={{ opacity: 1, y: 0 }}
            transition={{ duration: 0.45, delay: 0.26, ease: EASE }}
            className="mt-5 max-w-lg text-base text-[#BDAABD] sm:text-lg"
          >
            ICOMAT baseline (~800ms total intro): clean opacity and short upward settling without blockers or percentage loaders.
          </motion.p>

          <motion.div
            initial={reducedMotion ? false : { opacity: 0, y: 10 }}
            animate={{ opacity: 1, y: 0 }}
            transition={{ duration: 0.45, delay: 0.36, ease: EASE }}
          >
            <PrototypeCtaRow />
          </motion.div>
        </div>

        <motion.div
          initial={reducedMotion ? false : { opacity: 0, clipPath: "inset(8% 0% 8% 0% round 2rem)" }}
          animate={{ opacity: 1, clipPath: "inset(0% 0% 0% 0% round 2rem)" }}
          transition={{ duration: 0.55, delay: 0.18, ease: EASE }}
          className="flex justify-center lg:justify-end"
        >
          <PrototypePhoneFrame src={PRODUCT_SCREENS[3].src} alt={PRODUCT_SCREENS[3].alt} />
        </motion.div>
      </div>
    </section>
  );
}
