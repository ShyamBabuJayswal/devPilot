import { AfterLogin } from "@/components/app/after-login"

/** GitHub and Google logins end here. */
export default async function AuthCallback({ searchParams }: PageProps<"/auth/callback">) {
  const { account } = await searchParams
  return <AfterLogin account={account === "new" || account === "existing" ? account : undefined} />
}
