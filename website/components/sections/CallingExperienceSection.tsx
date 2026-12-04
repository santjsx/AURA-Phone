"use client";

import Image from "next/image";
import { useEffect, useRef, useState } from "react";
import { useReducedMotion } from "framer-motion";
import { PauseIcon, PlayIcon } from "@/components/icons/LineSignatureIcons";

/**
 * Calling Experience Section — Reference F (Orchid Geometric Footage Mask)
 * Frames authentic Android app footage inside a chamfered arch cutout,
 * defers playback until near viewport, pauses offscreen / on hidden tab,
 * and falls back cleanly on `prefers-reduced-motion` or save-data.
 */
export function CallingExperienceSection() {
  const reducedMotion = useReducedMotion();
  const containerRef = useRef<HTMLDivElement | null>(null);
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const [nearViewport, setNearViewport] = useState(false);
  const [userPaused, setUserPaused] = useState(false);
  const [playing, setPlaying] = useState(false);
  const [allowMotionVideo, setAllowMotionVideo] = useState(true);

  useEffect(() => {
    const connection = (navigator as Navigator & { connection?: { saveData?: boolean } })
      .connection;
    if (reducedMotion || connection?.saveData) {
      setAllowMotionVideo(false);
    }
  }, [reducedMotion]);

  useEffect(() => {
    const node = containerRef.current;
    if (!node || !allowMotionVideo) return;

    const io = new IntersectionObserver(
      (entries) => {
        const entry = entries[0];
        if (!entry) return;
        if (entry.isIntersecting) {
          setNearViewport(true);
          const video = videoRef.current;
          if (video && !userPaused) {
            video
              .play()
              .then(() => setPlaying(true))
              .catch(() => setPlaying(false));
          }
        } else {
          videoRef.current?.pause();
          setPlaying(false);
        }
      },
      { threshold: 0.25 },
    );
    io.observe(node);

    const onVisibility = () => {
      const video = videoRef.current;
      if (!video) return;
      if (document.hidden) {
        video.pause();
        setPlaying(false);
      } else if (nearViewport && !userPaused) {
        video
          .play()
          .then(() => setPlaying(true))
          .catch(() => setPlaying(false));
      }
    };
    document.addEventListener("visibilitychange", onVisibility);

    return () => {
      io.disconnect();
      document.removeEventListener("visibilitychange", onVisibility);
    };
  }, [allowMotionVideo, nearViewport, userPaused]);

  const togglePlayback = () => {
    const video = videoRef.current;
    if (!video) return;
    if (video.paused) {
      setUserPaused(false);
      video
        .play()
        .then(() => setPlaying(true))
        .catch(() => setPlaying(false));
    } else {
      setUserPaused(true);
      video.pause();
      setPlaying(false);
    }
  };

  return (
    <section
      id="calling"
      aria-labelledby="calling-heading"
      className="border-b border-white/10 bg-[#141019] py-20 sm:py-28"
    >
      <div className="mx-auto grid max-w-6xl items-center gap-12 px-5 sm:px-8 lg:grid-cols-[0.9fr_1.1fr] lg:gap-16">
        <div ref={containerRef} className="relative mx-auto w-[248px] sm:w-[276px]">
          <div className="overflow-hidden rounded-tl-[3.25rem] rounded-tr-[1.75rem] rounded-b-[2.25rem] border border-white/15 bg-[#201723] shadow-[0_30px_90px_-24px_rgba(0,0,0,0.88)]">
            {allowMotionVideo ? (
              <video
                ref={videoRef}
                className="aspect-[9/20] h-auto w-full object-cover"
                poster="/assets/screenshots/dialpad-t9.webp"
                muted
                playsInline
                loop
                preload={nearViewport ? "metadata" : "none"}
                onPlay={() => setPlaying(true)}
                onPause={() => setPlaying(false)}
              >
                {nearViewport && (
                  <source src="/assets/media/calling-flow.mp4" type="video/mp4" />
                )}
              </video>
            ) : (
              <Image
                src="/assets/screenshots/dialpad-t9.webp"
                alt="Line dialpad T9 matching Maya Lin before placing a native call"
                width={540}
                height={1200}
                loading="lazy"
                className="aspect-[9/20] h-auto w-full object-cover"
              />
            )}
          </div>

          {allowMotionVideo && (
            <button
              type="button"
              onClick={togglePlayback}
              aria-label={playing ? "Pause calling flow recording" : "Play calling flow recording"}
              aria-pressed={!playing}
              className="absolute bottom-4 right-4 inline-flex h-11 w-11 items-center justify-center rounded-full border border-white/15 bg-[#141019]/90 text-[#F7EFF6] backdrop-blur-sm transition-colors hover:border-[#FFD29C]/50 hover:bg-[#2C2231]"
            >
              {playing ? (
                <PauseIcon className="h-4 w-4" />
              ) : (
                <PlayIcon className="h-4 w-4" />
              )}
            </button>
          )}
        </div>

        <div>
          <h2
            id="calling-heading"
            className="text-balance text-3xl font-semibold tracking-tight text-[#F7EFF6] sm:text-4xl lg:text-5xl"
          >
            From dialpad tap to live call without clutter.
          </h2>
          <p className="mt-4 max-w-[48ch] text-pretty text-base leading-relaxed text-[#BDAABD]">
            Real Android Telecom state transitions keep connecting timers accurate, hand earpiece proximity control to InCallService, and prevent layout jitter across audio route switches.
          </p>

          <dl className="mt-8 grid gap-5 border-t border-white/10 pt-6 sm:grid-cols-2">
            <div>
              <dt className="text-sm font-medium text-[#F7EFF6]">Lock-screen safe intake</dt>
              <dd className="mt-1 text-sm text-[#BDAABD]">
                Requires press-and-hold sliding to answer or decline when locked, plus Simple Mode one-tap controls when preferred.
              </dd>
            </div>
            <div>
              <dt className="text-sm font-medium text-[#F7EFF6]">Service-owned proximity &amp; routes</dt>
              <dd className="mt-1 text-sm text-[#BDAABD]">
                Switches between earpiece, speaker, wired headset, and Bluetooth without dropping active calls or call state.
              </dd>
            </div>
          </dl>
        </div>
      </div>
    </section>
  );
}
