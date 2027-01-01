"use client"

import { useEffect, useRef, useState } from "react"
import Link from "next/link"
import { useRouter } from "next/navigation"
import { useQuery } from "@tanstack/react-query"

import { api, API_URL, type SignUp } from "@/lib/api"
import { AuthFrame } from "@/components/app/auth-frame"
import { AuthMessage } from "@/components/app/auth-message"
import { CodeForm, type Waiting } from "@/components/app/code-form"
import { GithubIcon } from "@/components/app/github-icon"
import { GoogleIcon } from "@/components/app/google-icon"
import { PasswordForm } from "@/components/app/password-form"
import { useUser } from "@/components/app/session"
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

export function AuthScreen({ mode }: { mode: "login" | "signup" }) {
  const text = TEXT[mode]
  const router = useRouter()
  const [leaving, setLeaving] = useState<"GitHub" | "Google" | null>(null)
  const [waiting, setWaiting] = useState<Waiting | null>(null)
  const [earlier, setEarlier] = useState<SignUp>()
  const { data: user } = useUser()
  const { data: login, error, refetch } = useQuery({ queryKey: ["login-info"], queryFn: api.loginInfo })
  // The website online always has a GitHub login, so its button does not wait for the server to say so.
  const github = login ? login.github.configured : API_URL === ""
  const google = login?.google.configured ?? false
  const here = useRef(false)

  useEffect(() => {
    here.current = true
    return () => {
      here.current = false
    }
  }, [])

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

  async function leave(name: "GitHub" | "Google") {
    setLeaving(name)
    // Without an answer yet, the server may still be asleep, and the browser would leave for an error page.
    const info = login ?? (await refetch({ cancelRefetch: false })).data
    if (!here.current) return
    const option = name === "GitHub" ? info?.github : info?.google
    if (!option?.configured) {
      setLeaving(null)
      return
    }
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
      <AuthMessage mode={mode} problem={error?.message} />
      <div className="rise flex flex-col gap-5 [--delay:80ms]">
        <PasswordForm mode={mode} disabled={leaving !== null} earlier={earlier} onCode={setWaiting} />
        {(github || google) && (
          <>
            <div className="flex items-center gap-3 text-sm text-muted-foreground">
              <span className="h-px flex-1 bg-border" />
              or
              <span className="h-px flex-1 bg-border" />
            </div>
            <div className="flex flex-col gap-3">
              {github && (
                <Button
                  variant="outline"
                  className="h-11 text-base"
                  disabled={leaving !== null}
                  onClick={() => leave("GitHub")}
                >
                  {leaving === "GitHub" ? <Spinner className="size-5" /> : <GithubIcon className="size-5" />}
                  {leaving === "GitHub" ? "Opening GitHub" : `${text.button} GitHub`}
                </Button>
              )}
              {google && (
                <Button
                  variant="outline"
                  className="h-11 text-base"
                  disabled={leaving !== null}
                  onClick={() => leave("Google")}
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
