import Link from "next/link"

import { cn } from "@/lib/utils"

const link = "underline-offset-4 hover:text-foreground hover:underline"

export function LegalLinks({ className }: { className?: string }) {
  return (
    <nav aria-label="Legal" className={cn("flex gap-6 text-sm text-muted-foreground", className)}>
      <Link href="/privacy" className={link}>
        Privacy
      </Link>
      <Link href="/terms" className={link}>
        Terms
      </Link>
    </nav>
  )
}
