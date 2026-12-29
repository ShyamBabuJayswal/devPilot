import type { NextConfig } from "next";

/** Other sites cannot show DevPilot in a frame and trick people into clicking, or send its forms elsewhere. */
const securityHeaders = [
  {
    key: "Content-Security-Policy",
    value: "frame-ancestors 'none'; base-uri 'self'; object-src 'none'; form-action 'self'",
  },
  { key: "X-Frame-Options", value: "DENY" },
  { key: "X-Content-Type-Options", value: "nosniff" },
  { key: "Referrer-Policy", value: "strict-origin-when-cross-origin" },
  { key: "Permissions-Policy", value: "camera=(), microphone=(), geolocation=(), payment=()" },
]

const nextConfig: NextConfig = {
  poweredByHeader: false,
  headers: async () => [{ source: "/:path*", headers: securityHeaders }],
  // With a BACKEND_URL, requests go to the website's own address and proxy.ts passes them on.
  env: process.env.BACKEND_URL ? { NEXT_PUBLIC_API_URL: "" } : {},
};

export default nextConfig;
