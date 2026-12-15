import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { readFile, readdir } from "node:fs/promises";
import { join, resolve } from "node:path";
import { fileURLToPath, pathToFileURL } from "node:url";

const { PGlite } = await import(pathToFileURL(resolve(process.argv[2])).href);
const repo = fileURLToPath(new URL("../", import.meta.url));
const db = new PGlite();
const a = "51000000-0000-4000-8000-000000000001";
const b = "51000000-0000-4000-8000-000000000002";
const workspaceA = "61000000-0000-4000-8000-000000000001";
const workspaceB = "61000000-0000-4000-8000-000000000002";
function asAccount(account, sql, args = []) {
    return db.transaction(async (tx) => {
        await tx.exec(account ? "SET LOCAL ROLE authenticated" : "SET LOCAL ROLE anon");
        await tx.query("SELECT set_config('request.jwt.claim.sub', $1, true)", [account ?? ""]);
        return (await tx.query(sql, args)).rows;
    });
}

async function setup() {
    await db.exec(`
        CREATE ROLE service_role; CREATE ROLE authenticated;
        CREATE ROLE anon;
        CREATE SCHEMA auth;
        CREATE TABLE auth.users (id uuid PRIMARY KEY, email_confirmed_at timestamptz, is_anonymous boolean);
        CREATE TABLE auth.sessions(
          id uuid primary key, user_id uuid references auth.users on delete cascade,
          created_at timestamptz default now(), not_after timestamptz
        );
        CREATE FUNCTION auth.uid() RETURNS uuid LANGUAGE sql STABLE AS $$
          SELECT nullif(current_setting('request.jwt.claim.sub', true), '')::uuid
        $$;
        GRANT USAGE ON SCHEMA auth TO authenticated, anon;
    `);
    const migrations = join(repo, "supabase/migrations");
    for (const file of (await readdir(migrations)).sort()) {
        if (file.endsWith(".sql") && file <= "20261214170000_h11_delete_account.sql") {
            await db.exec(await readFile(join(migrations, file), "utf8"));
        }
    }
    await db.query("INSERT INTO auth.users VALUES ($1, now(), false), ($2, now(), false)", [a, b]);
    await db.query("INSERT INTO public.workspaces (id, owner_id) VALUES ($1, $2), ($3, $4)", [workspaceA, a, workspaceB, b]);
    for (const account of [a, b]) {
        await asAccount(account, "SELECT * FROM public.ensure_personal_workspace('Europe/Minsk')");
    }
    const columns = [
        { id: "current", title: "Current", kind: "current_week", sort_key: "a" },
        { id: "next", title: "Next", kind: "next_week", sort_key: "b" },
        { id: "later", title: "Later", kind: "later", sort_key: "c" },
    ];
    await asAccount(a, "SELECT public.y01_create_project($1,$2,'project','A board','p','green',false,1,$3)", [workspaceA, randomUUID(), JSON.stringify(columns)]);
    await asAccount(b, "SELECT public.y01_create_project($1,$2,'control','B board','p','green',false,1,$3)", [workspaceB, randomUUID(), JSON.stringify(columns)]);
}
await setup()
async function accountRows(owner) {
  const snapshot = {}
  for (const table of ["public.projects","public.board_columns","assister_private.y01_operation_receipts",
                       "assister_private.y02_revision_heads","assister_private.y02_revision_events"]) {
    snapshot[table] = (await db.query("select * from "+table+" where owner_id=$1 order by 1",[owner])).rows
  }
  return snapshot
}
const control = await accountRows(b)
for (const rows of Object.values(control)) assert.ok(rows.length > 0)
async function login(account) {
  const id = randomUUID()
  await db.query("insert into auth.sessions(id,user_id) values ($1,$2)",[id,account])
  return id
}
const rpc = "select public.h11_request($1,$2,$3,$4) as outcome"
const call = (...args) => db.transaction(async tx => {
  await tx.exec("set local role service_role")
  return (await tx.query(rpc,args)).rows[0].outcome
})
// Run the actual Edge handler under Node. Only Auth and PostgREST are simulated.
let handler
const sessions = new Map()
const base = "https://fixture.invalid"
globalThis.Deno = {
  env: { get: key => key === "SUPABASE_URL" ? base : "test-key" },
  serve: callback => { handler = callback },
}
globalThis.fetch = async (url, options) => {
  if (url === base + "/auth/v1/user") {
    const id = sessions.get(options.headers.authorization)
    return id ? Response.json({id}) : Response.json({}, {status:401})
  }
  assert.equal(url, base + "/rest/v1/rpc/h11_request")
  assert.equal(options.headers.authorization, "Bearer test-key")
  const { action, ticket, account, sid } = JSON.parse(options.body)
  return Response.json(await call(action, ticket, account, sid))
}
await import("../supabase/functions/delete-account/index.ts")
function token(sub, session_id, method = "password") {
  const claims = {sub, session_id, amr:[{method}], role:"authenticated"}
  const value = "Bearer fixture." + Buffer.from(JSON.stringify(claims)).toString("base64url") + ".signature"
  sessions.set(value, sub)
  return value
}
async function edge(action, authorization, ticket) {
  const response = await handler(new Request(base, {
    method:"POST", headers: authorization ? { authorization } : {},
    body:JSON.stringify({action, ticket, account:b, sid:other}),
  }))
  return (await response.json()).result
}
const original = await login(a), other = await login(b)
const active = token(a,original)
assert.equal(await edge("prepare", "Bearer invalid.token.value"), "invalid")
const edgeTicket = await edge("prepare", active)
assert.match(edgeTicket, /^[a-f0-9-]{36}$/)
assert.equal(await edge("commit",active,edgeTicket),"invalid")
assert.equal(await edge("commit",token(a,await login(a),"otp"),edgeTicket),"invalid")
assert.equal(await edge("commit",token(b,await login(b)),edgeTicket),"invalid")
assert.equal(await edge("resolve",null,edgeTicket),"cancelled")
const prepare = async () => {
  const ticket = randomUUID()
  assert.equal(await call("prepare",ticket,a,original),"ready")
  return ticket
}
await assert.rejects(asAccount(a,rpc,["prepare",randomUUID(),a,original]),/permission denied/)
await assert.rejects(asAccount(null,rpc,["resolve",randomUUID(),null,null]),/permission denied/)
const cancelled = await prepare()
assert.equal(await call("resolve",cancelled,null,null),"cancelled")
assert.equal(await call("commit",cancelled,a,await login(a)),"cancelled")
const expired = await prepare()
await db.exec("update assister_private.h11_requests set started=now()-interval '6 minutes'")
assert.equal(await call("commit",expired,a,await login(a)),"cancelled")
const oldSession = await login(a)
await db.query("update auth.sessions set created_at=now()-interval '10 minutes' where id=$1",[oldSession])
const ticket = await edge("prepare",active)
assert.equal(await call("commit",ticket,a,oldSession),"invalid")
assert.equal(await call("commit",ticket,a,original),"invalid")
assert.equal(await call("commit",ticket,b,other),"invalid")
const fresh = await login(a)
await db.exec("create table hold_user (id uuid references auth.users); insert into hold_user values ('"+a+"')")
await assert.rejects(call("commit",ticket,a,fresh),/foreign key/)
assert.equal((await db.query("select count(*)::int as n from public.projects where owner_id=$1",[a])).rows[0].n,1)
await db.exec("drop table hold_user")
assert.equal(await edge("commit",token(a,fresh),ticket),"deleted")
assert.equal(await edge("resolve",null,ticket),"deleted")
assert.equal(await call("commit",ticket,a,fresh),"deleted")
for (const [table,column] of [["auth.users","id"],["auth.sessions","user_id"],["public.workspaces","owner_id"]]) {
  assert.deepEqual((await db.query("select distinct "+column+" as id from "+table)).rows,[{id:b}])
}
assert.deepEqual(await accountRows(b),control)
for (const rows of Object.values(await accountRows(a))) assert.deepEqual(rows,[])
assert.deepEqual((await db.query("select * from assister_private.h11_requests where owner_id is not null or original_session is not null")).rows,[])
await assert.rejects(asAccount(a,"select * from public.ensure_personal_workspace('Europe/Minsk')"))
await db.close()
console.log("H11_POSTGRES_OK")
