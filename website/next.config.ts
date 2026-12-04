import type { NextConfig } from "next";

const includePrototypes = process.env.LINE_PROTOTYPES === "1";

const nextConfig: NextConfig = {
  output: "export",
  images: {
    unoptimized: true,
  },
  // Prototypes use `.proto.tsx` so `npm run build` / Cloudflare Pages never exports them.
  pageExtensions: includePrototypes
    ? ["proto.tsx", "tsx", "ts", "jsx", "js"]
    : ["tsx", "ts", "jsx", "js"],
};

export default nextConfig;
