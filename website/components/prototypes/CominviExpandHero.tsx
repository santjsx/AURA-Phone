"use client";

import { motion, useReducedMotion } from "framer-motion";
import { PRODUCT_SCREENS } from "@/lib/release";
import { PrototypeCtaRow, PrototypePhoneFrame } from "./shared";

const EASE: [number, number, number, number] = [0.22, 1, 0.36, 1];

/**
 * Reference E — COMINVI (Expanding Window Reveal)
 * Pre-sized visual container expands smoothly via GPU clip-path while artwork stays 9:20 undistorted.
 */
export function CominviExpandHero() {
  const reducedMotion = useReducedMotion();

  return (
    <section
      aria-labelledby="proto-e-title"
      className="relative border-b border-white/10 bg-[#141019] px-5 py-14 sm:px-8 lg:py-20"
    >
      <div className="mx-auto grid max-w-6xl items-center gap-12 lg:grid-cols-[1fr_1fr]">
        <motion.div
          initial={reducedMotion ? false : { opacity: 0, y: 12 }}
          animate={{ opacity: 1, y: 0 }}
          transition={{ duration: 0.5, delay: 0.12, ease: EASE }}
        >
          <h2 id="proto-e-title" className="text-4xl font-semibold tracking-tight text-[#F7EFF6] sm:text-5xl">
            Make every call personal.
          </h2>
          <p className="mt-4 max-w-lg text-base text-[#BDAABD] sm:text-lg">
            COMINVI variant: the compact preview window opens outward into full phone proportions inside a fixed-ratio stage.
          </p>
          <PrototypeCtaRow />
        </motion.div>

        <div className="flex justify-center lg:justify-end">
          <motion.div
            initial={
              reducedMotion
                ? false
                : { clipPath: "inset(24% 26% 24% 26% round 2rem)", scale: 0.94, opacity: 0.85 }
            }
            animate={{ clipPath: "inset(0% 0% 0% 0% round 2rem)", scale: 1, opacity: 1 }}
            transition={{ duration: 0.68, ease: EASE }}
          >
            <PrototypePhoneFrame src={PRODUCT_SCREENS[1].src} alt={PRODUCT_SCREENS[1].alt} />
          </motion.div>
        </div>
      </div>
    </section>
  );
}
