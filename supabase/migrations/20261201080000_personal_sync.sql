-- Personal data sync: every person's habits, check-ins, entries (to-dos, events, journal),
-- private chats with 豚豚 and settings, so a new phone restores everything after login.
--
-- Every synced table has the same shape, so a new kind of record is just one more table:
--   user_id, id            the owner and the phone-made id (text), together the key
--   visibility             'private' (only the owner) or 'family' (the owner's family can read)
--   day                    the record's date when it has one, for queries by day
--   data                   the whole record as the phone stores it (new fields need no migration)
--   client_updated_at      when the phone last changed it (ms); the newest change wins
--   updated_at             when the server stored it; phones pull everything newer than their last pull
--   deleted                a tombstone, so other phones delete it too

-- True when the given person is in the caller's family (and is not the caller).
create or replace function public.in_my_family(uid uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select exists (
    select 1 from public.family_members m
     where m.user_id = uid and m.family_id = (select public.my_family())
  )
$$;
revoke all on function public.in_my_family(uuid) from public, anon;
grant execute on function public.in_my_family(uuid) to authenticated;

create or replace function public.sync_guard()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  -- An older edit from another phone never overwrites a newer one.
  if tg_op = 'UPDATE' and new.client_updated_at < old.client_updated_at then
    return old;
  end if;
  new.updated_at := now();
  return new;
end;
$$;

do $$
declare t text;
begin
  foreach t in array array['sync_habits', 'sync_checkins', 'sync_entries', 'sync_assistant', 'sync_settings', 'sync_memories'] loop
    execute format($f$
      create table if not exists public.%1$I (
        user_id uuid not null default auth.uid() references auth.users(id) on delete cascade,
        id text not null,
        visibility text not null default 'private' check (visibility in ('private', 'family')),
        day date,
        data jsonb not null default '{}'::jsonb,
        client_updated_at bigint not null default 0,
        updated_at timestamptz not null default now(),
        deleted boolean not null default false,
        primary key (user_id, id)
      );
      create index if not exists %1$s_pull_idx on public.%1$I (user_id, updated_at);
      create index if not exists %1$s_day_idx on public.%1$I (user_id, day) where visibility = 'family' and not deleted;
      alter table public.%1$I enable row level security;
      create trigger %1$s_guard before insert or update on public.%1$I for each row execute function public.sync_guard();
      create policy "%1$s: own write" on public.%1$I for insert to authenticated with check (user_id = (select auth.uid()));
      create policy "%1$s: own update" on public.%1$I for update to authenticated using (user_id = (select auth.uid())) with check (user_id = (select auth.uid()));
      create policy "%1$s: own delete" on public.%1$I for delete to authenticated using (user_id = (select auth.uid()));
    $f$, t);
  end loop;
end $$;

-- Reading: your own rows always; family members' rows only when they chose 'family'.
-- Chats with 豚豚 and settings are never readable by anyone else.
create policy "sync_habits: read" on public.sync_habits for select to authenticated
  using (user_id = (select auth.uid()) or (visibility = 'family' and public.in_my_family(user_id)));
create policy "sync_checkins: read" on public.sync_checkins for select to authenticated
  using (user_id = (select auth.uid()) or (visibility = 'family' and public.in_my_family(user_id)));
create policy "sync_entries: read" on public.sync_entries for select to authenticated
  using (user_id = (select auth.uid()) or (visibility = 'family' and public.in_my_family(user_id)));
create policy "sync_assistant: read own" on public.sync_assistant for select to authenticated
  using (user_id = (select auth.uid()));
create policy "sync_settings: read own" on public.sync_settings for select to authenticated
  using (user_id = (select auth.uid()));
create policy "sync_memories: read own" on public.sync_memories for select to authenticated
  using (user_id = (select auth.uid()));
