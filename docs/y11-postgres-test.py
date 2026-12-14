"""python3 docs/y11-postgres-test.py /path/to/.s.PGSQL.5432 (pg8000, disposable local cluster)."""
import json
import sys
import time
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from uuid import uuid4

from pg8000.native import Connection, DatabaseError

root = Path(__file__).resolve().parents[1]
database = 'y11_' + uuid4().hex
owner, workspace = str(uuid4()), str(uuid4())
feed = 'select data from public.y02_read_changes(0,200)'


def connect(name):
    return Connection('postgres', database=name, unix_sock=sys.argv[1])


def setup(db):
    db.run("""
        do $$ begin
          if not exists(select from pg_roles where rolname='authenticated') then create role authenticated; end if;
          if not exists(select from pg_roles where rolname='anon') then create role anon; end if;
        end $$;
        create schema auth;
        create table auth.users(id uuid primary key,email_confirmed_at timestamptz,is_anonymous boolean);
        create function auth.uid() returns uuid language sql stable as $$
          select nullif(current_setting('request.jwt.claim.sub',true),'')::uuid
        $$;
        grant usage on schema auth to authenticated,anon;
    """)
    for path in sorted((root / 'supabase/migrations').glob('*.sql')):
        if path.name <= '20261213120000_y11_close_weeks.sql':
            db.run(path.read_text())
    db.run("insert into auth.users values (:uid,now(),false)", uid=owner)
    db.run("select set_config('request.jwt.claim.sub',:uid,false)", uid=owner)


def seed(db, data):
    db.run("""insert into public.workspaces(id,owner_id,created_at,time_zone)
        values(:ws,:uid,cast(:day as date)::timestamp at time zone 'Europe/Minsk','Europe/Minsk')""",
           ws=workspace, uid=owner, day=data['weekStart'])

    def cards(column, rows):
        for i, card in enumerate(rows):
            db.run("""insert into public.cards(workspace_id,id,column_id,title,description,sort_key,
                is_done,carry_count,deadline,deleted_at,created_at,updated_at)
                values(:ws,:id,:col,:id,'description',:key,:done,:count,:deadline,:deleted,1,1)""",
                   ws=workspace, id=card['id'], col=column, key=chr(65+i), done=card.get('done', False),
                   count=card.get('carryCount', 0), deadline=card.get('deadline'),
                   deleted=1 if card.get('deleted') else None)

    for i, project in enumerate(data['projects']):
        db.run("""insert into public.projects(workspace_id,id,name,sort_key,is_pinned,created_at,updated_at,archived_at)
            values(:ws,:id,:id,:key,false,1,1,:archived)""", ws=workspace, id=project['id'],
               key=str(i), archived=1 if project.get('archived') else None)
        for j, col in enumerate(project['columns']):
            db.run("""insert into public.board_columns(workspace_id,id,project_id,title,kind,sort_key,created_at,updated_at)
                values(:ws,:id,:p,:id,:kind,:key,1,1)""", ws=workspace, id=col['id'], p=project['id'],
                   kind=col['kind'], key=str(j))
            cards(col['id'], col['cards'])
    cards(None, data.get('inbox', []))


def result(db):
    def cards(col=None, project=None, archive=False):
        rows = db.run("""select a.id,a.is_done,a.deleted_at,a.carry_count,a.deadline from public.cards a
            left join public.board_columns b on b.id=a.column_id and b.workspace_id=a.workspace_id
            where (a.archived_week_start is not null)=:archive and
            (case when :archive then b.project_id else a.column_id end) is not distinct from cast(:target as text)
            order by a.deleted_at nulls first,a.archived_sort_key,a.sort_key,a.id""",
                      archive=archive, target=project if archive else col)
        return [{k: v for k, v in dict(id=id, done=done, deleted=bool(deleted), carryCount=count, deadline=date).items() if v}
                for id, done, deleted, count, date in rows]

    projects, stats = [], []
    for p, archived, carried, raised in db.run("""select project_id,archived,carried,raised from
            public.closed_week_projects s join public.projects p on p.id=s.project_id order by p.sort_key"""):
        cols = db.run("select id from public.board_columns where project_id=:p order by sort_key", p=p)
        projects.append(dict(id=p, columns=[dict(id=c, cards=cards(c)) for c, in cols],
                             archive=cards(project=p, archive=True)))
        stats.append(dict(projectId=p, archived=archived, carried=carried, raised=raised))
    [(a, c, r, i, winners)] = db.run("""select archived_count,carried_count,raised_count,inbox_archived,
        most_carried::jsonb from public.closed_weeks""")
    assert [row[0] for row in db.run('select card_id from public.week_summary_cards order by position')] == winners
    return dict(projects=projects, inbox=cards(), inboxArchive=cards(archive=True),
                summary=dict(archived=a, carried=c, raised=r, inboxArchived=i, mostCarried=winners, byProject=stats))


def examples(db):
    for path in sorted((root / 'testdata/week-closing').glob('*.json')):
        fixture = json.loads(path.read_text())
        data = fixture['input']
        db.run('begin')
        seed(db, data)
        close = """select assister_private.y11_catch_up((cast(:day as date)+7)::timestamp
                   at time zone 'Europe/Minsk' - cast(:delta as interval))"""
        db.run(close, day=data['weekStart'], delta='1 millisecond')
        assert not db.run('select * from public.closed_weeks')
        for _ in range(2):
            db.run(close, day=data['weekStart'], delta='0 seconds')
        actual = result(db)
        assert actual == fixture['expected'], (path, actual)
        db.run('rollback')
        print(path.name, 'OK')


def transition(db):
    db.run('begin')
    seed(db, dict(weekStart='2026-11-23', projects=[]))
    db.run("""update public.workspaces set pending_time_zone='America/New_York',
        pending_time_zone_from=extract(epoch from timestamptz '2026-11-29 21:00Z')*1000""")
    for instant, count in [('2026-11-29 20:59Z', 0), ('2026-11-29 21:00Z', 1),
                           ('2026-12-07 04:59Z', 1), ('2026-12-07 05:00Z', 2)]:
        db.run("select assister_private.y11_catch_up(cast(:instant as timestamptz))", instant=instant)
        assert len(db.run("select * from public.closed_weeks")) == count
    db.run('rollback')
    print('Time zone transition OK')


def write_first(db):
    db.run('begin')
    data = json.loads((root / 'testdata/week-closing/08-fields-preserved.json').read_text())['input']
    data['weekStart'] = db.run("select (date_trunc('week',now() at time zone 'Europe/Minsk')::date-7)::text")[0][0]
    seed(db, data)
    db.run("""with other as (insert into auth.users values (gen_random_uuid(),now(),false) returning id)
        insert into public.workspaces(owner_id,time_zone,created_at)
        select id,'UTC',now()-interval '30 days' from other""")
    db.run("set local role authenticated")
    db.run("savepoint before_write")
    try:
        db.run("select public.y01_set_card_status(:ws,gen_random_uuid(),'missing',true,1)", ws=workspace)
        raise AssertionError('Expected unavailable target')
    except DatabaseError as error:
        assert error.args[0]['C'] == 'P0002'
        db.run('rollback to before_write')
    assert not db.run('select * from public.closed_weeks')
    assert db.run("select carry_count from public.cards where id='carried'") == [[1]]
    assert db.run("select public.y01_set_card_status(:ws,gen_random_uuid(),'raised',true,1)",
                  ws=workspace) == [['accepted']]
    db.run('reset role')
    assert db.run("select week_start from public.closed_weeks") == [[data['weekStart']]]
    assert db.run("select column_id,is_done,archived_week_start from public.cards where id='raised'") == [
        ['cur', True, None]]
    db.run('rollback')
    print('Write before read, failure rollback, account isolation OK')


def commit_after_wait(db, pid):
    try:
        for _ in range(100):
            if db.run('select pg_backend_pid()=any(pg_blocking_pids(:pid))', pid=pid)[0][0]:
                break
            time.sleep(.02)
        else:
            raise AssertionError('No concurrent lock wait')
    finally:
        db.run('commit')


def duplicate_operation(db, peer):
    operation = str(uuid4())
    sql = "select public.y01_set_card_text(:ws,:op,'carried','description',:value)"

    def submit(client, value='once'):
        return client.run(sql, ws=workspace, op=operation, value=value)

    pid = peer.run('select pg_backend_pid()')[0][0]
    before = len(db.run(feed))
    db.run('begin; set local role authenticated')
    assert submit(db) == [['accepted']]
    with ThreadPoolExecutor() as pool:
        future = pool.submit(submit, peer)
        commit_after_wait(db, pid)
        assert future.result() == [['accepted']]
    assert submit(peer) == [['accepted']]
    assert submit(peer, 'different') == [['conflict']]
    assert len(db.run(feed)) == before + 1
    assert db.run("select description from public.cards where id='carried'") == [['once']]
    assert db.run("select count(*) from assister_private.y01_operation_receipts where operation_id=:op",
                  op=operation) == [[1]]
    print('T06 S3 concurrent UUID, replay and payload conflict OK')


def race(db, peer):
    data = json.loads((root / 'testdata/week-closing/08-fields-preserved.json').read_text())['input']
    data['weekStart'] = db.run("select (date_trunc('week',now() at time zone 'Europe/Minsk')::date-21)::text")[0][0]
    seed(db, data)
    db.run("begin; set local role authenticated")
    first = db.run(feed)
    assert len(first) == 7
    db.run("rollback")
    assert not db.run("select * from public.closed_weeks")
    assert not db.run("select * from assister_private.y02_revision_events")
    peer.run("select set_config('request.jwt.claim.sub',:uid,false)", uid=owner)
    peer.run("set role authenticated; set statement_timeout='10s'")
    pid = peer.run('select pg_backend_pid()')[0][0]
    db.run("begin; set local role authenticated")
    first = db.run(feed)
    with ThreadPoolExecutor() as pool:
        future = pool.submit(peer.run, "select public.y04_read_snapshot(:ws,null,'card',null,100)", ws=workspace)
        commit_after_wait(db, pid)
        snapshot = future.result()[0][0]
    assert snapshot['revision'] == 7
    states = {row['id']: row['data'] for row in snapshot['rows']}
    assert all(states[k] == v for k, v in {v['id']: v for v, in first}.items())
    assert states['carried']['carry_count'] == 4 and states['raised']['carry_count'] == 4
    assert peer.run(feed) == first
    assert db.run('select archived_count,carried_count,raised_count from public.closed_weeks order by week_start') == [
        [1, 1, 1], [0, 2, 0], [0, 2, 0]]
    print('Concurrent feed/snapshot, rollback, replay, three weeks OK')


admin = connect('postgres')
admin.run('create database ' + database)
db, peer = connect(database), connect(database)
try:
    setup(db)
    examples(db)
    transition(db)
    write_first(db)
    race(db, peer)
    duplicate_operation(db, peer)
finally:
    db.close()
    peer.close()
    admin.run('drop database ' + database)
    admin.close()
