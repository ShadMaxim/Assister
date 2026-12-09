begin;
create function public.t06_powersync_test_create(p_id uuid, p_title text)
returns text language plpgsql security invoker set search_path = '' as $$
declare existing_title text;
begin
    if (select auth.uid()) is null then
        raise exception 'authentication required' using errcode = '42501';
    end if;
    insert into public.t06_powersync_cards(id, owner_id, title)
        values (p_id, (select auth.uid()), p_title)
        on conflict (id) do nothing;
    if found then return 'accepted'; end if;
    select title into existing_title from public.t06_powersync_cards
        where id = p_id and owner_id = (select auth.uid());
    if found and existing_title = p_title then return 'duplicate'; end if;
    return 'conflict';
end;
$$;
revoke all on function public.t06_powersync_test_create(uuid, text) from public, anon, authenticated;
grant execute on function public.t06_powersync_test_create(uuid, text) to authenticated;
commit;
