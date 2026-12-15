// Auth verifies each JWT before any claim is used. Recovery uses only an opaque
// capability, since after a successful delete neither JWT can be refreshed.
const base = Deno.env.get("SUPABASE_URL")!
const key = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!
const reply = (result: string, status = 200) =>
  Response.json({ result }, { status, headers: { "Cache-Control": "no-store" } })

Deno.serve(async (req) => {
  if (req.method !== "POST") return reply("invalid", 405)
  try {
    const { action, ticket: supplied } = await req.json()
    if (!["prepare", "commit", "resolve"].includes(action)) return reply("invalid", 400)
    const ticket = action === "prepare" ? crypto.randomUUID() : supplied
    if (typeof ticket !== "string" || !/^[0-9a-f-]{36}$/.test(ticket)) return reply("invalid", 400)
    let account = null, sid = null
    if (action !== "resolve") {
      const authorization = req.headers.get("authorization") ?? ""
      if (!/^Bearer [\w.-]+$/i.test(authorization)) return reply("invalid", 401)
      const user = await fetch(base + "/auth/v1/user", {
        headers: { apikey: key, authorization }, redirect: "error",
      })
      if (!user.ok) return reply("invalid", user.status)
      account = (await user.json()).id
      const jwt = authorization.split(".")[1].replaceAll("-", "+").replaceAll("_", "/")
      const claims = JSON.parse(atob(jwt))
      sid = claims.session_id
      if (!account || !sid || claims.sub !== account || claims.role !== "authenticated" ||
          (action === "commit" && !claims.amr?.some((x: { method: string }) => x.method === "password"))) {
        return reply("invalid", 403)
      }
    }
    const response = await fetch(base + "/rest/v1/rpc/h11_request", {
      method: "POST", redirect: "error",
      headers: { apikey: key, authorization: "Bearer " + key, "Content-Type": "application/json" },
      body: JSON.stringify({ action, ticket, account, sid }),
    })
    if (!response.ok) return reply("unknown", 503)
    const result = await response.json()
    return reply(result === "ready" ? ticket : result)
  } catch {
    return reply("unknown", 503)
  }
})
