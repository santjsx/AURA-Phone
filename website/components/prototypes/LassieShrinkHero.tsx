"use client";

import { useRef } from "react";
import { motion, useReducedMotion, useScroll, useTransform } from "framer-motion";
import { PRODUCT_SCREENS } from "@/lib/release";
import { PrototypeCtaRow, PrototypePhoneFrame } from "./shared";

/**
 * Reference D — Lassie (Bounded Scroll-Linked Shrinking Hero)
 * Local `useScroll({ target })` scales ONLY the composition frame (`1 -> 0.90`) across an explicit range.
 */
export function LassieShrinkHero() {
  const containerRef = useRef<HTMLDivElement | null>(null);
  const reducedMotion = useReducedMotion();
  const { scrollYProgress } = useScroll({
    target: containerRef,
    offset: ["start start", "end start"],
  });

  const frameScale = useTransform(scrollYProgress, [0, 1], [1, reducedMotion ? 1 : 0.9]);
  const frameOpacity = useTransform(scrollYProgress, [0, 0.85, 1], [1, 1, reducedMotion ? 1 : 0.72]);

  return (
    <section
      ref={containerRef}
      aria-labelledby="proto-d-title"
      className="relative min-h-[120dvh] border-b border-white/10 bg-[#141019] px-5 py-12 sm:px-8"
    >
      <div className="sticky top-16 mx-auto max-w-6xl">
        <motion.div
          style={{ scale: frameScale, opacity: frameOpacity }}
          className="origin-top rounded-[2rem] border border-white/10 bg-[#201723] p-6 sm:p-10 lg:grid lg:grid-cols-[1.15fr_0.85fr] lg:items-center lg:gap-12"
        >
          <div>
            <h2 id="proto-d-title" className="text-4xl font-semibold tracking-tight text-[#F7EFF6] sm:text-5xl">
              Make every call personal.
            </h2>
            <p className="mt-4 max-w-lg text-base text-[#BDAABD] sm:text-lg">
              Lassie shrink variant: scrolling inside this explicit track gently scales the poster stage down to 0.90 before passing control cleanly.
            </p>
            <PrototypeCtaRow />
          </div>

          <div className="mt-8 flex justify-center lg:mt-0 lg:justify-end">
            <PrototypePhoneFrame src={PRODUCT_SCREENS[0].src} alt={PRODUCT_SCREENS[0].alt} />
          </div>
        </motion.div>
      </div>
    </section>
  );
}
