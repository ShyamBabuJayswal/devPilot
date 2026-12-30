import type { Metadata } from "next"
import Link from "next/link"

import { SOURCE_URL } from "@/lib/site"
import { LegalPage, type Section } from "@/components/legal/legal-page"

export const metadata: Metadata = {
  title: "Privacy policy | DevPilot",
  description: "What DevPilot saves about you, who else sees it, and how to have it deleted",
}

const SECTIONS: Section[] = [
  {
    title: "The most important part",
    body: (
      <p>
        Your questions go to Google&apos;s Gemini AI on its free plan. On that plan, Google may use questions and
        answers to improve its products, and people at Google may read them. Do not write passwords, keys, personal
        details or anything secret in a chat.
      </p>
    ),
  },
  {
    title: "What DevPilot saves",
    body: (
      <ul>
        <li>
          <strong>If you sign up with email:</strong> your name, your email address and a hash of your password. The
          password itself is never saved.
        </li>
        <li>
          <strong>If you log in with GitHub:</strong> your GitHub id, username, name and picture, and an access
          token, which is encrypted. The token only allows reading your
          profile. DevPilot cannot see your private repos.
        </li>
        <li>
          <strong>Your repos and chats:</strong> the public repos you add, a copy of their code split into parts for
          searching, your questions and the answers.
        </li>
        <li>
          <strong>How much you use it:</strong> the number of questions and AI tokens per month, and when you last
          logged in.
        </li>
        <li>
          <strong>Help messages:</strong> what you write and the email address you give for the reply. A copy may be
          sent to the maintainer&apos;s own email.
        </li>
      </ul>
    ),
  },
  {
    title: "If you only use the demo",
    body: (
      <p>
        You need no account. Your own questions are not saved in the database, but they do go to Gemini. An answer can
        stay in the server&apos;s memory for up to an hour. To count questions, DevPilot keeps a keyed hash of your
        internet address until the next day.
      </p>
    ),
  },
  {
    title: "How long it stays",
    body: (
      <ul>
        <li>A chat is deleted 30 days after its last question, unless you keep it. You can delete it earlier yourself.</li>
        <li>A repo and its chats stay until you delete the repo.</li>
        <li>
          The first answer of a chat can be used again for up to 7 days, for anyone who asks the same about the same
          repo. It is saved without your name or the text of your question.
        </li>
        <li>Your account and help messages stay until your account is deleted.</li>
      </ul>
    ),
  },
  {
    title: "Who else handles your data",
    body: (
      <>
        <ul>
          <li>
            <strong>Google Gemini</strong> writes the answers and gets your questions, earlier messages of the chat and
            parts of the repo.
          </li>
          <li>
            <strong>OpenAI</strong> gets the same instead, if it is turned on and Gemini&apos;s free limit is used up.
          </li>
          <li>
            <strong>Vercel, Render and Neon</strong> run the website, the server and the database. They can keep
            technical logs, such as internet addresses.
          </li>
          <li>
            <strong>GitHub</strong> handles the GitHub login and gives DevPilot the public code.
          </li>
          <li>
            <strong>Email services</strong> such as Gmail deliver codes, password links and help messages.
          </li>
        </ul>
        <p>DevPilot does not sell your data, and it has no ads and no tracking.</p>
      </>
    ),
  },
  {
    title: "Who can see your chats",
    body: (
      <p>
        Other users cannot see them. If you share a chat, anyone with its link can read it until you stop sharing. The
        maintainer runs the database and could technically read what is in it.
      </p>
    ),
  },
  {
    title: "Cookies",
    body: (
      <p>
        DevPilot uses cookies only for logging in and staying logged in. Your browser also remembers a few settings,
        such as the dark theme. There are no advertising or tracking cookies, so there is no cookie popup.
      </p>
    ),
  },
  {
    title: "Delete your data or ask a question",
    body: (
      <p>
        You can delete chats and repos yourself. To have your whole account deleted, or to ask what is saved about you,
        write through the <Link href="/help">Help page</Link>. If you cannot log in, open an issue on{" "}
        <a href={`${SOURCE_URL}/issues`}>GitHub</a>. Issues are public, so leave out personal details.
      </p>
    ),
  },
  {
    title: "Changes",
    body: <p>When this policy changes, the new version and its date appear on this page.</p>,
  },
]

export default function PrivacyPage() {
  return (
    <LegalPage
      title="Privacy policy"
      intro="DevPilot is a free, open source project run by one developer. This page says what it saves about you and why."
      sections={SECTIONS}
    />
  )
}
