import type { MetadataRoute } from "next"

import { SITE_URL } from "@/lib/site"

/** Shared chats are not listed here: search engines must open them to see that they should stay out of search. */
export default function robots(): MetadataRoute.Robots {
  return {
    rules: { userAgent: "*", allow: "/", disallow: ["/api/", "/admin", "/auth/", "/dashboard", "/repos/"] },
    sitemap: `${SITE_URL}/sitemap.xml`,
  }
}
