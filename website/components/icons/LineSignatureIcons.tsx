import type { SVGProps } from "react";

/**
 * Exact approved Line brand artwork from `app/src/main/res/drawable/ic_aura_launcher.xml`
 * preserved on its native 512x512 geometry.
 */
export function LineBrandMark({
  className = "h-7 w-7",
  rounded = true,
}: {
  className?: string;
  rounded?: boolean;
}) {
  return (
    <svg
      viewBox="0 0 512 512"
      className={className}
      aria-hidden="true"
      focusable="false"
    >
      <defs>
        <linearGradient id="line-mark-bg" x1="0" y1="0" x2="512" y2="512" gradientUnits="userSpaceOnUse">
          <stop offset="0" stopColor="#15111F" />
          <stop offset="0.55" stopColor="#0D0B14" />
          <stop offset="1" stopColor="#09090E" />
        </linearGradient>
        <linearGradient id="line-mark-sunset" x1="77" y1="61" x2="450" y2="450" gradientUnits="userSpaceOnUse">
          <stop offset="0" stopColor="#FFC58C" />
          <stop offset="0.55" stopColor="#F58E99" />
          <stop offset="1" stopColor="#EA7FB5" />
        </linearGradient>
      </defs>
      <rect
        width="512"
        height="512"
        rx={rounded ? 112 : 0}
        fill="url(#line-mark-bg)"
      />
      <path
        d="M148,150 C148,131 163,116 182,116 C201,116 216,131 216,150 L216,196 C216,254 250,294 308,302 L344,307 C362,310 375,325 375,343 C375,363 359,378 339,378 L268,378 C190,378 148,326 148,246 Z"
        fill="url(#line-mark-sunset)"
      />
      <circle cx="332" cy="196" r="34" fill="#FFC58C" />
    </svg>
  );
}

type IconProps = SVGProps<SVGSVGElement>;

function SignatureSvg({ children, className = "h-5 w-5", ...props }: IconProps) {
  return (
    <svg
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.8"
      strokeLinecap="round"
      strokeLinejoin="round"
      className={className}
      aria-hidden="true"
      focusable="false"
      {...props}
    >
      {children}
    </svg>
  );
}

/** Matches `ic_line_download.xml` */
export function DownloadIcon(props: IconProps) {
  return (
    <SignatureSvg {...props}>
      <path d="M12 4.4V15.2" />
      <path d="M8.2 11.6L12 15.4L15.8 11.6" />
      <path d="M5 19.2H19" />
    </SignatureSvg>
  );
}

/** Matches `ic_line_shield_verified.xml` */
export function ShieldVerifiedIcon(props: IconProps) {
  return (
    <SignatureSvg {...props}>
      <path d="M12 3.4L19.2 6V11.4C19.2 16 16 19 12 20.6C8 19 4.8 16 4.8 11.4V6Z" />
      <path d="M9 12L11.1 14.1L15.2 9.9" />
    </SignatureSvg>
  );
}

/** Matches `ic_line_call.xml` */
export function CallIcon(props: IconProps) {
  return (
    <SignatureSvg {...props}>
      <path d="M6.1 3.6H8.2L9.7 7.6L7.5 9.6C8.7 12.1 11.9 15.3 14.4 16.5L16.4 14.3L20.4 15.8V17.9A2.2 2.2 0 0 1 18.1 20.1C10.6 19.7 4.3 13.4 3.9 5.9A2.2 2.2 0 0 1 6.1 3.6Z" />
    </SignatureSvg>
  );
}

/** Matches `ic_line_sim.xml` */
export function SimIcon(props: IconProps) {
  return (
    <SignatureSvg {...props}>
      <path d="M7.6 3.6H14L18.4 8V18.4A2 2 0 0 1 16.4 20.4H7.6A2 2 0 0 1 5.6 18.4V5.6A2 2 0 0 1 7.6 3.6Z" />
      <path d="M9.9 11.4H14.1A1.1 1.1 0 0 1 15.2 12.5V15.5A1.1 1.1 0 0 1 14.1 16.6H9.9A1.1 1.1 0 0 1 8.8 15.5V12.5A1.1 1.1 0 0 1 9.9 11.4Z" />
    </SignatureSvg>
  );
}

/** Matches `ic_line_contact_poster.xml` */
export function PosterIcon(props: IconProps) {
  return (
    <SignatureSvg {...props}>
      <path d="M7.1 3H16.9A2.5 2.5 0 0 1 19.4 5.5V18.5A2.5 2.5 0 0 1 16.9 21H7.1A2.5 2.5 0 0 1 4.6 18.5V5.5A2.5 2.5 0 0 1 7.1 3Z" />
      <circle cx="11.4" cy="8.4" r="2.1" />
      <path d="M7.4 16.6A4.2 3.8 0 0 1 15.4 16.6" />
      <circle cx="16" cy="6" r="0.95" fill="currentColor" stroke="none" />
    </SignatureSvg>
  );
}

/** Matches `ic_line_keypad.xml` */
export function KeypadIcon(props: IconProps) {
  const dots: Array<[number, number]> = [
    [6.5, 4.5],
    [12, 4.5],
    [17.5, 4.5],
    [6.5, 9.5],
    [12, 9.5],
    [17.5, 9.5],
    [6.5, 14.5],
    [12, 14.5],
    [17.5, 14.5],
    [12, 19.5],
  ];
  return (
    <SignatureSvg {...props}>
      {dots.map(([cx, cy], idx) => (
        <circle key={idx} cx={cx} cy={cy} r="1.25" fill="currentColor" stroke="none" />
      ))}
    </SignatureSvg>
  );
}

/** Matches `ic_line_copy.xml` */
export function CopyIcon(props: IconProps) {
  return (
    <SignatureSvg {...props}>
      <path d="M10.8 3.6H17.8A2.2 2.2 0 0 1 20 5.8V14.4A2.2 2.2 0 0 1 17.8 16.6H10.8A2.2 2.2 0 0 1 8.6 14.4V5.8A2.2 2.2 0 0 1 10.8 3.6Z" />
      <path d="M6.4 7.6H5.6A2 2 0 0 0 3.6 9.6V18.6A2 2 0 0 0 5.6 20.6H13.8A2 2 0 0 0 15.8 18.6V17.8" />
    </SignatureSvg>
  );
}

/** Matches `ic_line_check.xml` */
export function CheckIcon(props: IconProps) {
  return (
    <SignatureSvg {...props}>
      <path d="M5 12.6L9.6 17.2L19 7.6" />
    </SignatureSvg>
  );
}

/** Matches `ic_line_close.xml` */
export function CloseIcon(props: IconProps) {
  return (
    <SignatureSvg {...props}>
      <path d="M6 6L18 18" />
      <path d="M18 6L6 18" />
    </SignatureSvg>
  );
}

/** Matches `ic_line_resume.xml` */
export function PlayIcon(props: IconProps) {
  return (
    <SignatureSvg {...props}>
      <path d="M7.6 5.2A1.2 1.2 0 0 1 9.5 4.2L18.4 10.9A1.35 1.35 0 0 1 18.4 13.1L9.5 19.8A1.2 1.2 0 0 1 7.6 18.8Z" />
    </SignatureSvg>
  );
}

/** Matches `ic_line_hold.xml` */
export function PauseIcon(props: IconProps) {
  return (
    <SignatureSvg {...props}>
      <path d="M8 4.8H8.4A1.6 1.6 0 0 1 10 6.4V17.6A1.6 1.6 0 0 1 8.4 19.2H8A1.6 1.6 0 0 1 6.4 17.6V6.4A1.6 1.6 0 0 1 8 4.8Z" />
      <path d="M15.6 4.8H16A1.6 1.6 0 0 1 17.6 6.4V17.6A1.6 1.6 0 0 1 16 19.2H15.6A1.6 1.6 0 0 1 14 17.6V6.4A1.6 1.6 0 0 1 15.6 4.8Z" />
    </SignatureSvg>
  );
}

/** Line Signature scroll cue icon (24x24, 1.8 stroke) */
export function ArrowDownIcon(props: IconProps) {
  return (
    <SignatureSvg {...props}>
      <path d="M12 4.8V18.2" />
      <path d="M7.6 13.8L12 18.4L16.4 13.8" />
    </SignatureSvg>
  );
}
