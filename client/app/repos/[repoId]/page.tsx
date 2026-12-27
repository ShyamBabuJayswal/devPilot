import type { Metadata } from "next"

import { RequireUser } from "@/components/app/session"
import { ChatScreen } from "@/components/chat/chat-screen"

export const metadata: Metadata = { title: "Chat | DevPilot" }

export default async function RepoPage({ params }: PageProps<"/repos/[repoId]">) {
  const { repoId } = await params
  return (
    <div className="flex h-dvh flex-col">
      <RequireUser>
        <ChatScreen repoId={repoId} />
      </RequireUser>
    </div>
  )
}
