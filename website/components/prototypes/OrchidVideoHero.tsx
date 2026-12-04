"use client";

import Image from "next/image";
import { useEffect, useRef, useState } from "react";
import { motion, useReducedMotion } from "framer-motion";
import { PRODUCT_SCREENS } from "@/lib/release";
import { PauseIcon, PlayIcon } from "@/components/icons/LineSignatureIcons";
import { PrototypeCtaRow } from "./shared";

const EASE: [number, number, number, number] = [0.22, 1, 0.36, 1];

/**
 * Reference F — Orchid (Geometric Masked App Footage + Controls)
 * Uses a clean chamfered pill arch rather than a blob; pauses offscreen and on reduced motion.
 */
export function OrchidVideoHero({ videoSrc }: { videoSrc?: string }) {
  const reducedMotion = useReducedMotion();
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const wrapRef = useRef<HTMLDivElement | null>(null);
  const [paused, setPaused] = useState(Boolean(reducedMotion));

  useEffect(() => {
    const video = videoRef.current;
    const node = wrapRef.current;
    if (!video || !node || reducedMotion || !videoSrc) return;

    const io = new IntersectionObserver(
      (entries) => {
        const visible = entries[0]?.isIntersecting;
        if (visible && !paused) {
          video.play().catch(() => setPaused(true));
        } else {
          video.pause();
        }
      },
      { threshold: 0.25 },
    );
    io.observe(node);

    const onVisibility = () => {
      if (document.hidden) video.pause();
      else if (!paused) video.play().catch(() => {});
    };
    document.addEventListener("visibilitychange", onVisibility);

    return () => {
      io.disconnect();
      document.removeEventListener("visibilitychange", onVisibility);
    };
  }, [paused, reducedMotion, videoSrc]);

  const togglePlayback = () => {
    const video = videoRef.current;
    if (!video) return;
    if (video.paused) {
      video.play().then(() => setPaused(false)).catch(() => setPaused(true));
    } else {
      video.pause();
      setPaused(true);
    }
  };

  return (
    <section
      aria-labelledby="proto-f-title"
      className="relative border-b border-white/10 bg-[#141019] px-5 py-14 sm:px-8 lg:py-20"
    >
      <div className="mx-auto grid max-w-6xl items-center gap-12 lg:grid-cols-[1.05fr_0.95fr]">
        <div>
          <h2 id="proto-f-title" className="text-4xl font-semibold tracking-tight text-[#F7EFF6] sm:text-5xl">
            Make every call personal.
          </h2>
          <p className="mt-4 max-w-lg text-base text-[#BDAABD] sm:text-lg">
            Orchid variant: muted interaction footage framed inside an asymmetric arch cutout with explicit playback control and screenshot fallback.
          </p>
          <PrototypeCtaRow />
        </div>

        <motion.div
          ref={wrapRef}
          initial={reducedMotion ? false : { opacity: 0, y: 12 }}
          animate={{ opacity: 1, y: 0 }}
          transition={{ duration: 0.55, ease: EASE }}
          className="relative mx-auto aspect-[9/19] w-[240px] sm:w-[270px]"
        >
          <div className="h-full w-full overflow-hidden rounded-t-[8rem] rounded-b-[2rem] border border-white/12 bg-[#201723]">
            {videoSrc && !reducedMotion ? (
              <video
                ref={videoRef}
                className="h-full w-full object-cover"
                poster={PRODUCT_SCREENS[3].src}
                muted
                playsInline
                loop
                preload="none"
              >
                <source src={videoSrc} type="video/mp4" />
              </video>
            ) : (
              <Image
                src={PRODUCT_SCREENS[3].src}
                alt={PRODUCT_SCREENS[3].alt}
                width={540}
                height={1200}
                className="h-full w-full object-cover"
              />
            )}
          </div>

          {videoSrc && !reducedMotion && (
            <button
              type="button"
              onClick={togglePlayback}
              aria-label={paused ? "Play product recording" : "Pause product recording"}
              className="absolute bottom-3 right-3 inline-flex h-10 w-10 items-center justify-center rounded-full border border-white/15 bg-[#141019]/85 text-[#F7EFF6] backdrop-blur-sm transition-colors hover:bg-[#2C2231]"
            >
              {paused ? <PlayIcon className="h-4 w-4" /> : <PauseIcon className="h-4 w-4" />}
            </button>
          )}
        </motion.div>
      </div>
    </section>
  );
}
