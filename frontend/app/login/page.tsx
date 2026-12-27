import type { Metadata } from "next"

import { AuthScreen } from "@/components/app/auth-screen"

export const metadata: Metadata = { title: "Log in | DevPilot" }

export default async function LoginPage({ searchParams }: PageProps<"/login">) {
  const { error, signed_out, reset } = await searchParams
  const notice = signed_out ? "You have signed out." : reset ? "Your password is changed. Log in with the new one." : undefined
  return <AuthScreen mode="login" error={typeof error === "string" ? error : undefined} notice={notice} />
}
