"use client"

import { useEffect, useState } from "react"
import Link from "next/link"
import { useRouter } from "next/navigation"
import { useQuery } from "@tanstack/react-query"

import { api, API_URL, DEACTIVATED, EMAIL_TAKEN, type LoginOption, type SignUp } from "@/lib/api"
import { AuthFrame } from "@/components/app/auth-frame"
import { CodeForm, type Waiting } from "@/components/app/code-form"
import { GithubIcon } from "@/components/app/github-icon"
import { GoogleIcon } from "@/components/app/google-icon"
import { PasswordForm } from "@/components/app/password-form"
import { useUser } from "@/components/app/session"
import { Alert, AlertDescription } from "@/components/ui/alert"
import { Button } from "@/components/ui/button"
import { Spinner } from "@/components/ui/spinner"
import { INTENT } from "@/components/app/after-login"
import { updateWorld } from "@/components/world/store"

const TEXT = {
  login: {
    title: "Welcome back",
    intro: "Log in to pick up your repos and chats where you left them.",
    button: "Log in with",
    otherText: "New to DevPilot?",
    otherLink: "Create an account",
    otherHref: "/signup",
  },
  signup: {
    title: "Create your account",
    intro: "Use your email address, or an account you already have.",
    button: "Sign up with",
    otherText: "Already have an account?",
    otherLink: "Log in",
    otherHref: "/login",
  },
}

export function AuthScreen({
  mode,
  error: loginError,
  notice,
}: {
  mode: "login" | "signup"
  /** Why the last login did not work, as sent by the backend. */
  error?: string
  /** Good news to show, such as after signing out. */
  notice?: string
}) {
  const text = TEXT[mode]
  const router = useRouter()
  const [leaving, setLeaving] = useState<"GitHub" | "Google" | null>(null)
  const [waiting, setWaiting] = useState<Waiting | null>(null)
  const [earlier, setEarlier] = useState<SignUp>()
  const { data: user } = useUser()
  const { data: login, error } = useQuery({ queryKey: ["login-info"], queryFn: api.loginInfo })

  useEffect(() => {
    if (user) router.replace("/auth/callback")
  }, [user, router])

  // The browser can bring this page back from memory, with the button still waiting.
  useEffect(() => {
    const reset = () => {
      setLeaving(null)
      updateWorld({ warp: false })
    }
    window.addEventListener("pageshow", reset)
    return () => window.removeEventListener("pageshow", reset)
  }, [])

  const problem =
    error?.message ??
    (loginError === DEACTIVATED
      ? "Your account is deactivated. Try a new account."
      : loginError === EMAIL_TAKEN
        ? "An account with this email address already exists. Log in with your password."
        : loginError
          ? "The login was not finished. Please try again."
          : null)

  function leave(name: "GitHub" | "Google", option: LoginOption) {
    setLeaving(name)
    sessionStorage.setItem(INTENT, mode)
    updateWorld({ warp: true })
    window.location.assign(API_URL + option.url)
  }

  if (waiting) {
    return (
      <AuthFrame
        title="Check your email"
        intro={`Enter the 6-digit code we sent to ${waiting.details.email}. If you cannot find it, look in spam.`}
      >
        <CodeForm
          waiting={waiting}
          onBack={() => {
            setEarlier(waiting.details)
            setWaiting(null)
          }}
        />
      </AuthFrame>
    )
  }

  return (
    <AuthFrame title={text.title} intro={text.intro}>
      {problem ? (
        <Alert variant="destructive" className="rise">
          <AlertDescription>{problem}</AlertDescription>
        </Alert>
      ) : (
        notice && (
          <p role="status" className="rise rounded-lg bg-muted px-3 py-2 text-sm">
            {notice}
          </p>
        )
      )}
      <div className="rise flex flex-col gap-5 [--delay:80ms]">
        <PasswordForm mode={mode} disabled={leaving !== null} earlier={earlier} onCode={setWaiting} />
        {(login?.github.configured || login?.google.configured) && (
          <>
            <div className="flex items-center gap-3 text-sm text-muted-foreground">
              <span className="h-px flex-1 bg-border" />
              or
              <span className="h-px flex-1 bg-border" />
            </div>
            <div className="flex flex-col gap-3">
              {login.github.configured && (
                <Button
                  variant="outline"
                  className="h-11 text-base"
                  disabled={leaving !== null}
                  onClick={() => leave("GitHub", login.github)}
                >
                  {leaving === "GitHub" ? <Spinner className="size-5" /> : <GithubIcon className="size-5" />}
                  {leaving === "GitHub" ? "Opening GitHub" : `${text.button} GitHub`}
                </Button>
              )}
              {login.google.configured && (
                <Button
                  variant="outline"
                  className="h-11 text-base"
                  disabled={leaving !== null}
                  onClick={() => leave("Google", login.google)}
                >
                  {leaving === "Google" ? <Spinner className="size-5" /> : <GoogleIcon className="size-5" />}
                  {leaving === "Google" ? "Opening Google" : `${text.button} Google`}
                </Button>
              )}
              <p className="text-sm text-pretty text-muted-foreground">
                DevPilot reads only your basic profile. It cannot see your private repos.
              </p>
            </div>
          </>
        )}
      </div>
      {mode === "signup" && (
        <p className="rise text-sm text-pretty text-muted-foreground [--delay:160ms]">
          By creating an account, you agree to the{" "}
          <Link href="/terms" className="underline underline-offset-4 hover:text-foreground">
            terms
          </Link>{" "}
          and the{" "}
          <Link href="/privacy" className="underline underline-offset-4 hover:text-foreground">
            privacy policy
          </Link>
          .
        </p>
      )}
      <p className="rise text-sm [--delay:160ms]">
        {text.otherText}{" "}
        <Link href={text.otherHref} className="font-medium text-link underline-offset-4 hover:underline">
          {text.otherLink}
        </Link>
      </p>
    </AuthFrame>
  )
}
