"use client";

import { motion, useReducedMotion } from "framer-motion";
import { PRODUCT_SCREENS } from "@/lib/release";
import { PrototypeCtaRow, PrototypePhoneFrame } from "./shared";

const EASE: [number, number, number, number] = [0.22, 1, 0.36, 1];

/**
 * Reference G — United Carriers (Circular Mask Reveal -> Full Poster)
 * Evokes a caller avatar circle opening into the full Contact Poster layout.
 */
export function UnitedCircularHero() {
  const reducedMotion = useReducedMotion();

  return (
    <section
      aria-labelledby="proto-g-title"
      className="relative border-b border-white/10 bg-[#141019] px-5 py-14 sm:px-8 lg:py-20"
    >
      <div className="mx-auto grid max-w-6xl items-center gap-12 lg:grid-cols-[1fr_1fr]">
        <div className="flex justify-center lg:order-2 lg:justify-end">
          <motion.div
            initial={reducedMotion ? false : { clipPath: "circle(16% at 50% 42%)" }}
            animate={{ clipPath: "circle(90% at 50% 50%)" }}
            transition={{ duration: 0.78, ease: EASE }}
            className="rounded-[2rem]"
          >
            <PrototypePhoneFrame src={PRODUCT_SCREENS[2].src} alt={PRODUCT_SCREENS[2].alt} />
          </motion.div>
        </div>

        <motion.div
          initial={reducedMotion ? false : { opacity: 0, y: 14 }}
          animate={{ opacity: 1, y: 0 }}
          transition={{ duration: 0.55, delay: 0.18, ease: EASE }}
          className="lg:order-1"
        >
          <h2 id="proto-g-title" className="text-4xl font-semibold tracking-tight text-[#F7EFF6] sm:text-5xl">
            Make every call personal.
          </h2>
          <p className="mt-4 max-w-lg text-base text-[#BDAABD] sm:text-lg">
            United Carriers variant: a circular aperture expands smoothly into a fullscreen incoming Contact Poster without pointer interception.
          </p>
          <PrototypeCtaRow />
        </motion.div>
      </div>
    </section>
  );
}
