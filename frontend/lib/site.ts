/** The website's public address, used in the sitemap and link previews. Vercel sets the variable by itself. */
export const SITE_URL = process.env.VERCEL_PROJECT_PRODUCTION_URL
  ? `https://${process.env.VERCEL_PROJECT_PRODUCTION_URL}`
  : "http://localhost:3000"

export const SOURCE_URL = "https://github.com/ShyamBabuJayswal/devPilot"
