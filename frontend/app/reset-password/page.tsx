import type { Metadata } from "next"

import { ResetPassword } from "@/components/app/reset-forms"

export const metadata: Metadata = { title: "Choose a new password | DevPilot" }

export default function ResetPasswordPage() {
  return <ResetPassword />
}
