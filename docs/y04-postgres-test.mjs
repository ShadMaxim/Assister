/** Run with Node and the dist/index.js from @electric-sql/pglite 0.3.14. */
import assert from "node:assert/strict";
import { execFileSync, spawn } from "node:child_process";
import { randomUUID } from "node:crypto";
import { once } from "node:events";
import { mkdtemp, readFile, readdir, rm, writeFile } from "node:fs/promises";
import { createServer } from "node:https";
import { tmpdir } from "node:os";
import { join, resolve } from "node:path";
import { fileURLToPath, pathToFileURL } from "node:url";

const { PGlite } = await import(pathToFileURL(resolve(process.argv[2])).href);
const repo = fileURLToPath(new URL("../", import.meta.url));
const db = new PGlite();
const a = "51000000-0000-4000-8000-000000000001";
const b = "51000000-0000-4000-8000-000000000002";
const workspaceA = "61000000-0000-4000-8000-000000000001";
const workspaceB = "61000000-0000-4000-8000-000000000002";
const key = "fixture-public-key";
const accounts = {
    "Bearer fixture-token-a": a,
    "Bearer fixture-token-b": b,
};
const snapshotCall = "SELECT public.y04_read_snapshot($1, $2, $3, $4, $5) AS result";
const temp = await mkdtemp(join(tmpdir(), "assister-y04-tls-"));
let server;

function asAccount(account, sql, args = []) {
    return db.transaction(async (tx) => {
        await tx.exec(account ? "SET LOCAL ROLE authenticated" : "SET LOCAL ROLE anon");
        await tx.query("SELECT set_config('request.jwt.claim.sub', $1, true)", [account ?? ""]);
        return (await tx.query(sql, args)).rows;
    });
}

async function setup() {
    await db.exec(`
        CREATE ROLE authenticated;
        CREATE ROLE anon;
        CREATE SCHEMA auth;
        CREATE TABLE auth.users (id uuid PRIMARY KEY, email_confirmed_at timestamptz, is_anonymous boolean);
        CREATE FUNCTION auth.uid() RETURNS uuid LANGUAGE sql STABLE AS $$
          SELECT nullif(current_setting('request.jwt.claim.sub', true), '')::uuid
        $$;
        GRANT USAGE ON SCHEMA auth TO authenticated, anon;
    `);
    const migrations = join(repo, "supabase/migrations");
    for (const file of (await readdir(migrations)).sort()) {
        if (file.endsWith(".sql") && file <= "20261212210000_y04_snapshot.sql") {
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
    await asAccount(a, "SELECT public.y01_create_column($1,$2,'custom','project','Custom','d',1)", [workspaceA, randomUUID()]);
    // Server data seeded before the journal need not appear in the incremental feed.
    await db.query(`
        INSERT INTO public.cards
          (workspace_id, owner_id, id, column_id, title, description, sort_key, is_done, carry_count, created_at, updated_at)
        SELECT $1, $2, 'card-' || lpad(n::text,3,'0'), 'custom', 'Test ' || n, '',
               's' || lpad(n::text,3,'0'), false, 0, 1, 1
        FROM generate_series(1,205) n
    `, [workspaceA, a]);
    await asAccount(b, "SELECT public.y01_create_card($1,$2,'b-only',NULL,'B only','s','manual',1,NULL,NULL)", [workspaceB, randomUUID()]);
    await assert.rejects(asAccount(null, snapshotCall, [workspaceA, null, "card", null, 1]), { code: "42501" });
    await assert.rejects(asAccount(b, snapshotCall, [workspaceA, null, "card", null, 1]), { code: "42501" });
    await assert.rejects(asAccount(a, snapshotCall, [workspaceA, null, "unknown", null, 1]), { code: "22023" });
    const [{ result: first }] = await asAccount(a, snapshotCall, [workspaceA, null, "card", null, 1]);
    const [{ result: next }] = await asAccount(a, snapshotCall, [workspaceA, first.revision, "card", first.rows[0].id, 1]);
    assert.equal(first.rows[0].id, "card-001");
    assert.equal(next.rows[0].id, "card-002");
    assert.equal(Object.hasOwn(first.rows[0].data, "owner_id"), false);
    return first.revision;
}

async function transition(action, baseRevision) {
    if (action === "/fixture/delete-column") {
        const moves = Array.from({ length: 205 }, (_, i) => {
            const index = String(i + 1).padStart(3, "0");
            return { id: "card-" + index, sort_key: "m" + index };
        });
        await asAccount(a, "SELECT public.y01_delete_column($1,$2,'custom','later',$3)", [workspaceA, randomUUID(), JSON.stringify(moves)]);
        await assert.rejects(asAccount(a, snapshotCall, [workspaceA, baseRevision, "card", null, 1]), { code: "PT409" });
    } else {
        const deletion = randomUUID();
        await asAccount(a, "SELECT public.y01_delete_card($1,$2,'card-001')", [workspaceA, deletion]);
        const [{ result }] = await asAccount(a, snapshotCall, [workspaceA, null, "card", null, 1]);
        assert.equal(result.rows[0].delete_operation_id, deletion);
        assert.equal(typeof result.rows[0].data.deleted_at, "number");
        await db.transaction(async (tx) => {
            await tx.query("DELETE FROM assister_private.y02_revision_events WHERE owner_id=$1", [a]);
            await tx.query("UPDATE assister_private.y02_revision_heads SET min_after_revision=last_revision WHERE owner_id=$1", [a]);
        });
    }
}

try {
    const baseRevision = await setup();
    const java = execFileSync("/usr/libexec/java_home", ["-v", "21"], { encoding: "utf8" }).trim();
    const config = join(temp, "openssl.cnf");
    const cert = join(temp, "cert.pem");
    const privateKey = join(temp, "key.pem");
    const trust = join(temp, "trust.p12");
    await writeFile(config, "[req]\ndistinguished_name=dn\nx509_extensions=ext\nprompt=no\n[dn]\nCN=localhost\n[ext]\nsubjectAltName=DNS:localhost\n");
    execFileSync("openssl", ["req", "-x509", "-newkey", "rsa:2048", "-nodes", "-days", "1",
        "-keyout", privateKey, "-out", cert, "-config", config], { stdio: "ignore" });
    execFileSync(join(java, "bin/keytool"), ["-importcert", "-noprompt", "-alias", "fixture", "-file", cert,
        "-keystore", trust, "-storetype", "PKCS12", "-storepass", "fixture-password"], { stdio: "ignore" });

    server = createServer({ cert: await readFile(cert), key: await readFile(privateKey) }, async (request, response) => {
        const account = accounts[request.headers.authorization];
        try {
            if (request.method !== "POST") return response.writeHead(405).end();
            if (["/fixture/delete-column", "/fixture/delete-card-and-prune"].includes(request.url)) {
                await transition(request.url, baseRevision);
                return response.writeHead(204).end();
            }
            if (!account || request.headers.apikey !== key) return response.writeHead(403).end("{}");
            let body = "";
            for await (const chunk of request) body += chunk;
            const p = JSON.parse(body);
            let result;
            if (request.url === "/rest/v1/rpc/y04_read_snapshot") {
                const [{ result: page }] = await asAccount(account, snapshotCall,
                    [p.p_workspace, p.p_revision, p.p_entity_type, p.p_after_id, p.p_limit]);
                result = page;
            } else if (request.url === "/rest/v1/rpc/y01_set_card_text") {
                const [row] = await asAccount(account,
                    "SELECT public.y01_set_card_text($1,$2,$3,$4,$5) AS result",
                    [p.p_workspace, p.p_operation, p.p_card, p.p_field, p.p_value]);
                result = row.result;
            } else if (request.url === "/rest/v1/rpc/y02_read_changes") {
                result = await asAccount(account, "SELECT * FROM public.y02_read_changes($1,$2)", [p.p_after, p.p_limit]);
            } else {
                return response.writeHead(404).end();
            }
            response.writeHead(200, { "Content-Type": "application/json" }).end(JSON.stringify(result));
        } catch (error) {
            const status = { PT409: 409, PT410: 410, "42501": 403, "22023": 400, P0002: 404 }[error.code] ?? 500;
            if (status === 500) console.error(error.message);
            response.writeHead(status, { "Content-Type": "application/json" })
                .end(JSON.stringify({ code: error.code, message: error.message }));
        }
    });
    server.listen(0, "127.0.0.1");
    await once(server, "listening");
    const gradle = spawn("./gradlew", ["--console=plain", ":shared:data:board:desktopTest", "--tests", "*RevisionDownloadLiveTest"], {
        cwd: repo,
        env: {
            ...process.env,
            JAVA_HOME: java,
            JAVA_TOOL_OPTIONS: "-Djavax.net.ssl.trustStore=" + trust + " -Djavax.net.ssl.trustStorePassword=fixture-password",
            ASSISTER_Y04_TEST_URL: "https://localhost:" + server.address().port,
        },
        stdio: "inherit",
    });
    const [exit] = await once(gradle, "exit");
    assert.equal(exit, 0);
    console.log("Y04_POSTGRES_TLS_OK");
    console.log("Y05_POSTGRES_TLS_OK");
} finally {
    if (server) await new Promise((done) => server.close(done));
    await db.close();
    await rm(temp, { recursive: true, force: true });
}
