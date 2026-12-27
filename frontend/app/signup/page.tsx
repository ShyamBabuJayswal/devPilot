import type { Metadata } from "next"

import { AuthScreen } from "@/components/app/auth-screen"

export const metadata: Metadata = { title: "Create your account | DevPilot" }

export default function SignupPage() {
  return <AuthScreen mode="signup" />
}
