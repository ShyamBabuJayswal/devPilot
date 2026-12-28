import type { NextConfig } from "next";

const nextConfig: NextConfig = {
  // With a BACKEND_URL, requests go to the website's own address and proxy.ts passes them on.
  env: process.env.BACKEND_URL ? { NEXT_PUBLIC_API_URL: "" } : {},
};

export default nextConfig;
