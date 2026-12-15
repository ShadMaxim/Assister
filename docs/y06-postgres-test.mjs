import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import { resolve } from "node:path";
import { pathToFileURL } from "node:url";

const { PGlite } = await import(pathToFileURL(resolve(process.argv[2])).href);
const db = new PGlite();
const a = "51000000-0000-4000-8000-000000000001";
const b = "51000000-0000-4000-8000-000000000002";
await db.exec(`
    create role authenticated;
    create role anon;
    create schema auth;
    create schema realtime;
    create schema assister_private;
    create table assister_private.y02_revision_heads(owner_id uuid primary key,last_revision bigint);
    create table realtime.messages(extension text, payload jsonb, event text, topic text, private boolean);
    alter table realtime.messages enable row level security;
    grant usage on schema realtime,auth to authenticated;
    grant select on realtime.messages to authenticated;
    create function auth.uid() returns uuid language sql stable as $$
        select current_setting('request.jwt.claim.sub')::uuid
    $$;
    create function realtime.topic() returns text language sql stable as $$
        select current_setting('realtime.topic')
    $$;
    create function realtime.send(jsonb,text,text,boolean) returns void language sql as $$
        insert into realtime.messages values ('broadcast',$1,$2,$3,$4)
    $$;
`);
await db.exec(await readFile(new URL("../supabase/migrations/20261215120000_y06_revision_signal.sql",import.meta.url),"utf8"));
await db.query("insert into assister_private.y02_revision_heads values ($1,0)", [a]);
await db.exec("update assister_private.y02_revision_heads set last_revision=1; update assister_private.y02_revision_heads set last_revision=1");
assert.deepEqual((await db.query("select * from realtime.messages")).rows,
    [{extension:"broadcast",payload:{},event:"revision",topic:"sync:"+a,private:true}]);
for (const user of [a,b]) {
    await db.transaction(async tx => {
        await tx.exec(`set local role authenticated; set local request.jwt.claim.sub='${user}'; set local realtime.topic='sync:${a}'`);
        assert.equal((await tx.query("select * from realtime.messages")).rows.length, user === a ? 1 : 0);
    });
}
await db.exec("drop function realtime.send(jsonb,text,text,boolean); update assister_private.y02_revision_heads set last_revision=2");
assert.equal((await db.query("select last_revision from assister_private.y02_revision_heads")).rows[0].last_revision,2);
await db.close();
console.log("Y06_POSTGRES_OK");
