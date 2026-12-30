import type { Metadata } from "next"

import { Header } from "@/components/app/header"
import { HelpForm } from "@/components/app/help-form"
import { RequireUser } from "@/components/app/session"
import { LegalLinks } from "@/components/legal/legal-links"

export const metadata: Metadata = { title: "Help | DevPilot" }

export default function HelpPage() {
  return (
    <>
      <Header />
      <RequireUser>
        <HelpForm />
        <LegalLinks className="mx-auto w-full max-w-xl px-4 pb-10" />
      </RequireUser>
    </>
  )
}
