import type { Metadata } from "next"
import { Geist_Mono, Inter } from "next/font/google"

import "./globals.css"
import { SITE_URL } from "@/lib/site"
import { cn } from "@/lib/utils"
import { QueryProvider } from "@/components/providers/query-provider"
import { ThemeProvider } from "@/components/providers/theme-provider"
import { Toaster } from "@/components/ui/toast"
import { WakingNotice } from "@/components/app/waking-notice"
import { World } from "@/components/world/world"

const inter = Inter({ subsets: ["latin"], variable: "--font-sans" })
const geistMono = Geist_Mono({ variable: "--font-geist-mono", subsets: ["latin"] })

export const metadata: Metadata = {
  metadataBase: new URL(SITE_URL),
  title: "DevPilot",
  description: "Paste a link to a public GitHub repo and ask about its code. Answers link to the files and lines they used.",
  openGraph: { siteName: "DevPilot", type: "website" },
  twitter: { card: "summary_large_image" },
}

export default function RootLayout({ children }: LayoutProps<"/">) {
  return (
    <html
      lang="en"
      className={cn("h-full font-sans antialiased", inter.variable, geistMono.variable)}
      suppressHydrationWarning
    >
      <body className="flex min-h-full flex-col">
        <QueryProvider>
          <ThemeProvider attribute="class" defaultTheme="system" enableSystem disableTransitionOnChange>
            <World />
            <Toaster>{children}</Toaster>
            <WakingNotice />
          </ThemeProvider>
        </QueryProvider>
      </body>
    </html>
  )
}
