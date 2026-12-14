import path from "node:path";
import type { NextConfig } from "next";

const nextConfig: NextConfig = {
  // export: static files the Spring Boot app serves itself, from the same origin as the API (the single image,
  // built with NEXT_OUTPUT=export NEXT_PUBLIC_API_URL=). Without it, `next build` makes a standalone server build.
  // No trailingSlash: the backend forwards /insights to /insights.html and /ask to /ask.html.
  output: process.env.NEXT_OUTPUT === "export" ? "export" : process.env.VERCEL ? undefined : "standalone",
  reactStrictMode: true,
  turbopack: { root: path.resolve(process.cwd()) },
};

export default nextConfig;
