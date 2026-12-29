import type { Metadata } from "next"

import { Header } from "@/components/app/header"
import { SharedChat } from "@/components/chat/shared-chat"

// Only people who were given the link should find the chat.
export const metadata: Metadata = { title: "Shared chat | DevPilot", robots: { index: false, follow: false } }

export default async function SharePage({ params }: PageProps<"/share/[token]">) {
  const { token } = await params
  return (
    <>
      <Header />
      <SharedChat token={token} />
    </>
  )
}
