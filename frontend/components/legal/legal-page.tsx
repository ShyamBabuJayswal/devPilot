import { Header } from "@/components/app/header"
import { LegalLinks } from "@/components/legal/legal-links"

export type Section = { title: string; body: React.ReactNode }

/** The privacy policy and the terms. */
export function LegalPage({ title, intro, sections }: { title: string; intro: string; sections: Section[] }) {
  return (
    <>
      <Header />
      <main className="mx-auto flex w-full max-w-2xl flex-1 flex-col gap-10 px-4 py-10 lg:py-14">
        <div className="flex flex-col gap-3">
          <h1 className="title">{title}</h1>
          <p className="text-pretty text-muted-foreground">{intro}</p>
          <p className="text-sm text-muted-foreground">Last changed on 30 December 2026</p>
        </div>
        {sections.map((section) => (
          <section key={section.title} className="flex flex-col gap-3">
            <h2 className="text-xl font-medium">{section.title}</h2>
            <div className="flex flex-col gap-3 leading-relaxed [&_a]:text-link [&_a]:underline [&_a]:underline-offset-4 [&_li+li]:mt-2 [&_ul]:list-disc [&_ul]:pl-5">
              {section.body}
            </div>
          </section>
        ))}
        <LegalLinks className="border-t pt-6" />
      </main>
    </>
  )
}
