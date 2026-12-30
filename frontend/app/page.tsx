import type { Metadata } from "next"

import { Header } from "@/components/app/header"
import { Story } from "@/components/home/story"
import { LegalLinks } from "@/components/legal/legal-links"

export const metadata: Metadata = { title: "Understand any GitHub repo | DevPilot" }

export default function Home() {
  return (
    <>
      <Header floating />
      <Story />
      <footer className="border-t bg-background px-6 py-5 lg:px-12">
        <LegalLinks className="justify-center" />
      </footer>
    </>
  )
}
