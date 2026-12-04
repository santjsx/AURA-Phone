"use client";

import { useRef } from "react";
import { motion, useReducedMotion, useScroll, useTransform } from "framer-motion";
import { PRODUCT_SCREENS } from "@/lib/release";
import { PrototypeCtaRow, PrototypePhoneFrame } from "./shared";

const EASE: [number, number, number, number] = [0.22, 1, 0.36, 1];

/**
 * Reference A — Telha Clarke (Animated Logo Reveal)
 * Preserves exact `ic_aura_launcher.xml` mark geometry in a clipped mask,
 * reveals the L-sweep and sunset orb with restrained offset, then settles with scroll parallax.
 */
export function TelhaLogoHero() {
  const sectionRef = useRef<HTMLElement | null>(null);
  const reducedMotion = useReducedMotion();
  const { scrollYProgress } = useScroll({
    target: sectionRef,
    offset: ["start start", "end start"],
  });
  const markParallax = useTransform(scrollYProgress, [0, 1], [0, reducedMotion ? 0 : -28]);

  return (
    <section
      ref={sectionRef}
      aria-labelledby="proto-a-title"
      className="relative overflow-hidden border-b border-white/10 bg-[#141019] px-5 py-14 sm:px-8 lg:py-20"
    >
      <div className="mx-auto grid max-w-6xl items-center gap-12 lg:grid-cols-[1.15fr_0.85fr]">
        <div>
          <motion.div
            style={{ y: markParallax }}
            className="mb-7 inline-flex items-center gap-4 overflow-hidden"
          >
            <svg
              viewBox="0 0 512 512"
              className="h-14 w-14 overflow-hidden rounded-2xl border border-white/10"
              aria-hidden="true"
            >
              <defs>
                <linearGradient id="proto-a-bg" x1="0" y1="0" x2="512" y2="512" gradientUnits="userSpaceOnUse">
                  <stop offset="0" stopColor="#15111F" />
                  <stop offset="0.55" stopColor="#0D0B14" />
                  <stop offset="1" stopColor="#09090E" />
                </linearGradient>
                <linearGradient id="proto-a-sunset" x1="77" y1="61" x2="450" y2="450" gradientUnits="userSpaceOnUse">
                  <stop offset="0" stopColor="#FFC58C" />
                  <stop offset="0.55" stopColor="#F58E99" />
                  <stop offset="1" stopColor="#EA7FB5" />
                </linearGradient>
              </defs>
              <rect width="512" height="512" fill="url(#proto-a-bg)" />
              <motion.path
                d="M148,150 C148,131 163,116 182,116 C201,116 216,131 216,150 L216,196 C216,254 250,294 308,302 L344,307 C362,310 375,325 375,343 C375,363 359,378 339,378 L268,378 C190,378 148,326 148,246 Z"
                fill="url(#proto-a-sunset)"
                initial={reducedMotion ? false : { opacity: 0, y: 26 }}
                animate={{ opacity: 1, y: 0 }}
                transition={{ duration: 0.55, ease: EASE }}
              />
              <motion.circle
                cx="332"
                cy="196"
                r="34"
                fill="#FFC58C"
                initial={reducedMotion ? false : { opacity: 0, scale: 0.72 }}
                animate={{ opacity: 1, scale: 1 }}
                transition={{ duration: 0.45, delay: 0.16, ease: EASE }}
              />
            </svg>
            <div className="overflow-hidden">
              <motion.span
                initial={reducedMotion ? false : { y: "100%", opacity: 0 }}
                animate={{ y: 0, opacity: 1 }}
                transition={{ duration: 0.5, delay: 0.12, ease: EASE }}
                className="font-editorial block text-3xl tracking-tight text-[#F7EFF6]"
              >
                Line
              </motion.span>
            </div>
          </motion.div>

          <h2 id="proto-a-title" className="text-4xl font-semibold tracking-tight text-[#F7EFF6] sm:text-5xl">
            Make every call personal.
          </h2>
          <p className="mt-4 max-w-xl text-base text-[#BDAABD] sm:text-lg">
            Telha Clarke variant: the brand L-sweep and sunset orb enter independently from restrained clipped offsets while the CTA remains interactive from frame zero.
          </p>
          <PrototypeCtaRow />
        </div>

        <motion.div
          initial={reducedMotion ? false : { opacity: 0, y: 18 }}
          animate={{ opacity: 1, y: 0 }}
          transition={{ duration: 0.65, delay: 0.2, ease: EASE }}
          className="flex justify-center lg:justify-end"
        >
          <PrototypePhoneFrame src={PRODUCT_SCREENS[3].src} alt={PRODUCT_SCREENS[3].alt} />
        </motion.div>
      </div>
    </section>
  );
}
