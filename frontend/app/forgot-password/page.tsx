import type { Metadata } from "next"

import { ForgotPassword } from "@/components/app/reset-forms"

export const metadata: Metadata = { title: "Forgot password | DevPilot" }

export default function ForgotPasswordPage() {
  return <ForgotPassword />
}
