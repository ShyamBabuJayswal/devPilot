import type { Metadata } from "next"
import Link from "next/link"

import { SOURCE_URL } from "@/lib/site"
import { LegalPage, type Section } from "@/components/legal/legal-page"

export const metadata: Metadata = {
  title: "Terms | DevPilot",
  description: "The rules for using DevPilot",
}

const SECTIONS: Section[] = [
  {
    title: "Who can use it",
    body: (
      <p>
        You must be at least 18 years old. DevPilot runs on the free plan of Google&apos;s Gemini AI, and Google does
        not allow apps on that plan to serve people in the European Economic Area, Switzerland or the United Kingdom.
        Please do not use this website from there.
      </p>
    ),
  },
  {
    title: "Your account",
    body: <p>Use your own details, keep your password to yourself, and tell us if somebody else gets into your account.</p>,
  },
  {
    title: "What is not allowed",
    body: (
      <ul>
        <li>Getting around the limits, for example with several accounts or a script.</li>
        <li>Attacking DevPilot, or trying to reach other people&apos;s data.</li>
        <li>Using it for anything illegal or to harm others.</li>
        <li>Putting passwords, keys or other people&apos;s personal details into chats.</li>
      </ul>
    ),
  },
  {
    title: "Answers can be wrong",
    body: (
      <p>
        An AI writes the answers, and it makes mistakes. Every answer names the files it used, so check them before you
        rely on it. Answers are not professional advice.
      </p>
    ),
  },
  {
    title: "Code from GitHub",
    body: (
      <p>
        The code belongs to the people who wrote it, and its own license still applies. Add only public repos that you
        are allowed to use this way.
      </p>
    ),
  },
  {
    title: "No guarantees",
    body: (
      <p>
        DevPilot is free and comes as it is. It can be slow, stop working, lose data or close at any time, so keep your
        own copy of anything important. As far as the law allows, the maintainer is not liable for damage that comes
        from using it.
      </p>
    ),
  },
  {
    title: "Ending an account",
    body: (
      <p>
        You can stop at any time and ask for your account to be deleted through the <Link href="/help">Help page</Link>.
        Accounts that break these terms can be deactivated or deleted.
      </p>
    ),
  },
  {
    title: "Other rules",
    body: (
      <p>
        The <Link href="/privacy">privacy policy</Link> says what happens to your data. DevPilot&apos;s own code is on{" "}
        <a href={SOURCE_URL}>GitHub</a> under its own license. When these terms change, the new version and its date
        appear on this page.
      </p>
    ),
  },
]

export default function TermsPage() {
  return (
    <LegalPage title="Terms" intro="The rules for using this website. By using DevPilot, you agree to them." sections={SECTIONS} />
  )
}
