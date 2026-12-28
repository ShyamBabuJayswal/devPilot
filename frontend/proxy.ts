import { NextResponse, type NextRequest } from "next/server"

/**
 * Online, the browser only talks to the website, and the website passes requests on to the backend. So the login
 * cookie belongs to the website's own address, which every browser accepts. On your own computer BACKEND_URL is not
 * set, and the browser talks to the backend directly.
 */
export function proxy(request: NextRequest) {
  const backend = process.env.BACKEND_URL
  if (!backend) return NextResponse.next()

  const headers = new Headers(request.headers)
  headers.set("x-devpilot-key", process.env.PROXY_KEY ?? "")
  // The host sets x-real-ip itself, so visitors cannot choose their address.
  headers.set("x-devpilot-visitor", request.headers.get("x-real-ip") ?? "")
  const { pathname, search } = request.nextUrl
  return NextResponse.rewrite(new URL(pathname + search, backend), { request: { headers } })
}

export const config = {
  matcher: ["/api/:path*", "/oauth2/:path*", "/login/oauth2/:path*"],
}
