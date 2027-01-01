import type { Metadata } from "next"

import { AuthScreen } from "@/components/app/auth-screen"

export const metadata: Metadata = { title: "Log in | DevPilot" }

export default function LoginPage() {
  return <AuthScreen mode="login" />
}
