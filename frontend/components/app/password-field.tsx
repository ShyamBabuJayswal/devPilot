"use client"

import { useState } from "react"
import { EyeIcon, EyeOffIcon } from "lucide-react"

import { InputGroup, InputGroupAddon, InputGroupButton, InputGroupInput } from "@/components/ui/input-group"
import { Label } from "@/components/ui/label"

/** A password input with a button that shows what was typed. */
export function PasswordField({
  label = "Password",
  value,
  onChange,
  isNew = false,
}: {
  label?: string
  value: string
  onChange: (value: string) => void
  /** Lets password managers suggest a new password, and shows the rule. */
  isNew?: boolean
}) {
  const [visible, setVisible] = useState(false)

  return (
    <div className="flex flex-col gap-2">
      <Label htmlFor="password">{label}</Label>
      <InputGroup className="h-11">
        <InputGroupInput
          id="password"
          type={visible ? "text" : "password"}
          autoComplete={isNew ? "new-password" : "current-password"}
          autoCapitalize="none"
          spellCheck={false}
          className="h-full text-base md:text-base"
          value={value}
          onChange={(event) => onChange(event.target.value)}
          minLength={isNew ? 8 : undefined}
          maxLength={72}
          aria-describedby={isNew ? "password-rule" : undefined}
          required
        />
        <InputGroupAddon align="inline-end">
          <InputGroupButton
            size="icon-sm"
            aria-label={visible ? "Hide password" : "Show password"}
            onClick={() => setVisible(!visible)}
          >
            {visible ? <EyeOffIcon /> : <EyeIcon />}
          </InputGroupButton>
        </InputGroupAddon>
      </InputGroup>
      {isNew && (
        <p id="password-rule" className="text-sm text-muted-foreground">
          At least 8 characters
        </p>
      )}
    </div>
  )
}
