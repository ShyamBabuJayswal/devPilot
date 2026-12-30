import type { MetadataRoute } from "next"

import { SITE_URL } from "@/lib/site"

/** The pages that anyone can open without an account. */
export default function sitemap(): MetadataRoute.Sitemap {
  return ["", "/demo", "/signup", "/login", "/privacy", "/terms"].map((path) => ({ url: SITE_URL + path }))
}
