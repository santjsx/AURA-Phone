import type { Metadata, Viewport } from "next";
import { Bodoni_Moda, Manrope } from "next/font/google";
import "./globals.css";
import { LINE_RELEASE } from "@/lib/release";

const manrope = Manrope({
  subsets: ["latin"],
  weight: ["400", "500", "600", "700"],
  variable: "--font-manrope",
  display: "swap",
});

const bodoniModa = Bodoni_Moda({
  subsets: ["latin"],
  weight: ["400", "500", "600"],
  variable: "--font-display-serif",
  display: "swap",
});

export const viewport: Viewport = {
  themeColor: "#141019",
  colorScheme: "dark",
  width: "device-width",
  initialScale: 1,
};

export const metadata: Metadata = {
  metadataBase: new URL(LINE_RELEASE.siteUrl),
  title: {
    default: "Line — Native Android Dialer",
    template: "%s — Line",
  },
  description:
    "Line is a native Android dialer with custom contact posters, lock-screen safe call controls, dual-SIM routing, and on-device call screening.",
  alternates: {
    canonical: "/",
  },
  icons: {
    icon: [{ url: "/assets/logo.png", type: "image/png" }],
    apple: [{ url: "/assets/logo.png", type: "image/png" }],
  },
  openGraph: {
    type: "website",
    url: LINE_RELEASE.siteUrl,
    siteName: "Line",
    title: "Line — Make every call personal.",
    description:
      "A native Android dialer with custom contact posters, fast T9 search, dual-SIM routing, and private on-device screening.",
    images: [
      {
        url: "/assets/screenshots/calling.webp",
        width: 540,
        height: 1200,
        alt: "Line active call interface on Android",
      },
    ],
  },
  twitter: {
    card: "summary_large_image",
    title: "Line — Make every call personal.",
    description:
      "A native Android dialer with custom contact posters and thoughtful calling controls.",
    images: ["/assets/screenshots/calling.webp"],
  },
};

export default function RootLayout({
  children,
}: Readonly<{
  children: React.ReactNode;
}>) {
  return (
    <html
      lang="en"
      className={`${manrope.variable} ${bodoniModa.variable} dark`}
      suppressHydrationWarning
    >
      <body className="min-h-[100dvh] bg-[#141019] text-[#F7EFF6] antialiased">
        {children}
      </body>
    </html>
  );
}
