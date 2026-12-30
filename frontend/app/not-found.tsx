import type { Metadata } from "next"
import Link from "next/link"

import { AuthFrame } from "@/components/app/auth-frame"
import { buttonVariants } from "@/components/ui/button"

export const metadata: Metadata = { title: "Page not found | DevPilot" }

export default function NotFound() {
  return (
    <AuthFrame title="Page not found" intro="The link may be wrong, or the page may have moved.">
      <div className="rise flex flex-col gap-3 [--delay:80ms]">
        <Link href="/" className={buttonVariants({ className: "h-11 text-base" })}>
          Go to the home page
        </Link>
        <Link href="/demo" className={buttonVariants({ variant: "outline", className: "h-11 text-base" })}>
          Try the demo
        </Link>
      </div>
    </AuthFrame>
  )
}
