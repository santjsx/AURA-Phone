"use client";

import Image from "next/image";
import { useRef } from "react";
import { motion, useReducedMotion, useScroll, useTransform } from "framer-motion";
import { ArrowDownIcon, DownloadIcon } from "@/components/icons/LineSignatureIcons";
import { LINE_RELEASE } from "@/lib/release";

const EASE: [number, number, number, number] = [0.22, 1, 0.36, 1];

/**
 * Production Hero — synthesizes References B (ICOMAT fast ~0.8s cadence),
 * C (Better Off editorial Line wordmark), E (COMINVI clean window wipe),
 * and D (Lassie bounded scroll-linked subtle scale into the showcase).
 *
 * Notice all text content renders visible in SSR HTML (never `opacity: 0` gated on JS)
 * so first paint, reduced motion, and non-JS visitors get immediate readability.
 */
export function HeroSection() {
  const sectionRef = useRef<HTMLElement | null>(null);
  const reducedMotion = useReducedMotion();

  const { scrollYProgress } = useScroll({
    target: sectionRef,
    // Start at `start 64px` (below the sticky header) so `scrollY === 0` keeps wordmark unclipped.
    offset: ["start 64px", "end start"],
  });

  // Bounded Lassie-inspired contraction (`1 -> 0.94`) only on the phone stage.
  const phoneScale = useTransform(scrollYProgress, [0, 1], [1, reducedMotion ? 1 : 0.94]);
  const wordmarkY = useTransform(scrollYProgress, [0, 1], [0, reducedMotion ? 0 : 18]);

  const heroScreen = {
    src: "/assets/screenshots/poster-calling.webp",
    alt: "Line active call screen showing Maya Lin custom serif Contact Poster over dark gradient dock",
    width: 540,
    height: 1200,
  };

  return (
    <section
      id="top"
      ref={sectionRef}
      aria-labelledby="hero-title"
      className="vice-sunset-wash relative overflow-hidden border-b border-white/10"
    >
      <div className="mx-auto max-w-6xl px-5 pb-16 pt-8 sm:px-8 sm:pb-20 sm:pt-12 lg:pb-24">
        {/* Better Off editorial display wordmark (decorative only, screen-reader hidden) */}
        <motion.div
          style={{ y: wordmarkY }}
          aria-hidden="true"
          className="relative mb-3 select-none overflow-hidden"
        >
          <span className="font-editorial block text-[clamp(4.25rem,17vw,12rem)] font-normal leading-[0.86] tracking-[-0.04em] text-[#2C2231]">
            Line
          </span>
          <motion.span
            initial={reducedMotion ? false : { clipPath: "inset(0 100% 0 0)" }}
            animate={{ clipPath: "inset(0 0% 0 0)" }}
            transition={{ duration: 0.65, ease: EASE }}
            className="font-editorial pointer-events-none absolute inset-0 block bg-gradient-to-r from-[#F7EFF6] via-[#FFD29C] to-[#EB85B8] bg-clip-text text-[clamp(4.25rem,17vw,12rem)] font-normal leading-[0.86] tracking-[-0.04em] text-transparent"
          >
            Line
          </motion.span>
        </motion.div>

        <div className="relative z-10 grid items-center gap-10 lg:grid-cols-[1.08fr_0.92fr] lg:gap-12">
          {/* Primary product narrative & CTA */}
          <motion.div
            initial={reducedMotion ? false : { y: 12 }}
            animate={{ y: 0 }}
            transition={{ duration: 0.6, delay: 0.12, ease: EASE }}
            className="max-w-xl"
          >
            <h1
              id="hero-title"
              className="text-balance text-4xl font-semibold tracking-tight text-[#F7EFF6] sm:text-5xl lg:text-6xl lg:leading-[1.04]"
            >
              Make every call personal.
            </h1>

            <p className="mt-5 max-w-[46ch] text-pretty text-base leading-relaxed text-[#BDAABD] sm:text-lg">
              A native Android dialer with custom contact posters, fixed-geometry T9 dialing, and lock-screen safe call controls.
            </p>

            <div className="mt-8 flex flex-wrap items-center gap-4">
              <a
                href={LINE_RELEASE.apkDownloadUrl}
                className="inline-flex min-h-12 items-center gap-2.5 rounded-full bg-[#F7EFF6] px-6 py-3 text-base font-semibold text-[#141019] transition-transform duration-300 ease-[cubic-bezier(0.22,1,0.36,1)] hover:-translate-y-0.5 hover:bg-[#FFD29C] active:scale-[0.98]"
              >
                <DownloadIcon className="h-5 w-5" />
                <span>Download for Android</span>
              </a>

              <a
                href={LINE_RELEASE.repoUrl}
                target="_blank"
                rel="noopener noreferrer"
                className="inline-flex min-h-12 items-center px-2 text-sm font-medium text-[#BDAABD] underline decoration-white/25 underline-offset-4 transition-colors duration-200 hover:text-[#F7EFF6] hover:decoration-[#FFD29C]"
              >
                Source on GitHub
              </a>
            </div>

            <dl className="mt-8 flex flex-wrap gap-x-8 gap-y-2 border-t border-white/10 pt-5 text-sm text-[#BDAABD]">
              <div className="flex items-center gap-2">
                <dt className="text-[#A997AF]">Version</dt>
                <dd className="font-medium text-[#F7EFF6]">{LINE_RELEASE.version}</dd>
              </div>
              <div className="flex items-center gap-2">
                <dt className="text-[#A997AF]">Requires</dt>
                <dd className="font-medium text-[#F7EFF6]">{LINE_RELEASE.minAndroid}+</dd>
              </div>
              <div className="flex items-center gap-2">
                <dt className="text-[#A997AF]">Size</dt>
                <dd className="font-medium text-[#F7EFF6]">{LINE_RELEASE.apkSizeLabel}</dd>
              </div>
            </dl>

            <div className="mt-7 hidden sm:block">
              <a
                href="#showcase"
                className="inline-flex min-h-11 items-center gap-2 text-xs font-medium tracking-wider text-[#A997AF] uppercase transition-colors hover:text-[#F7EFF6]"
              >
                <ArrowDownIcon className="h-4 w-4 text-[#FFD29C]" />
                <span>Explore the interface</span>
              </a>
            </div>
          </motion.div>

          {/* COMINVI pre-sized expanding window reveal + Lassie scroll scale */}
          <div className="flex justify-center lg:-mt-16 lg:justify-end">
            <motion.figure
              style={{ scale: phoneScale }}
              initial={
                reducedMotion
                  ? false
                  : { clipPath: "inset(14% 12% 14% 12% round 2.25rem)", scale: 0.96 }
              }
              animate={{ clipPath: "inset(0% 0% 0% 0% round 2.25rem)", scale: 1 }}
              transition={{ duration: 0.72, delay: 0.14, ease: EASE }}
              className="w-[248px] origin-top overflow-hidden rounded-[2.25rem] border border-white/15 bg-[#201723] shadow-[0_32px_90px_-24px_rgba(0,0,0,0.9)] sm:w-[276px]"
            >
              <Image
                src={heroScreen.src}
                alt={heroScreen.alt}
                width={heroScreen.width}
                height={heroScreen.height}
                priority
                className="aspect-[9/20] h-auto w-full object-cover"
              />
            </motion.figure>
          </div>
        </div>
      </div>
    </section>
  );
}
