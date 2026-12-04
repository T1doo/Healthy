-- Family cheers (safe to run more than once): a like, a "加油" or a 豚豚 sticker sent to someone's check-in.
-- A cheer points at one shared check-in (owner, day, item). Only check-ins the owner shows the
-- family can be cheered: the row must be in shared_checkins and its item must not be private.

create table if not exists public.cheers (
  id bigint generated always as identity primary key,
  family_id uuid not null references public.families(id) on delete cascade,
  from_user uuid not null default auth.uid() references auth.users(id) on delete cascade,
  to_user uuid not null references auth.users(id) on delete cascade,
  day date not null,
  habit_id text not null,
  -- like | cheer | sticker. Text, not an enum, so new kinds need no type change.
  kind text not null check (kind in ('like', 'cheer', 'sticker')),
  -- For stickers: {"src":"builtin","pack":..,"id":..}. Also the item's name for notifications.
  meta jsonb not null default '{}'::jsonb,
  seen_at timestamptz,
  created_at timestamptz not null default now(),
  check (from_user <> to_user),
  check (pg_column_size(meta) <= 2048)
);

-- One like and one 加油 per person per check-in; stickers can be sent more than once.
create unique index if not exists cheers_once_idx on public.cheers (from_user, to_user, day, habit_id, kind)
  where kind in ('like', 'cheer');
create index if not exists cheers_family_day_idx on public.cheers (family_id, day);
create index if not exists cheers_to_user_idx on public.cheers (to_user, id desc);
create index if not exists cheers_from_user_idx on public.cheers (from_user);

-- True when (owner, day, item) is a check-in the owner shares with the caller's family.
create or replace function public.cheerable(owner uuid, d date, item text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select exists (
    select 1 from public.shared_checkins s
    where s.user_id = owner and s.day = d and s.habit_id = item
      and s.family_id = (select public.my_family())
  ) and not exists (
    select 1 from public.sync_habits h
    where h.user_id = owner and h.id = item and h.visibility = 'private'
  )
$$;
revoke all on function public.cheerable(uuid, date, text) from public, anon;
grant execute on function public.cheerable(uuid, date, text) to authenticated;

alter table public.cheers enable row level security;

drop policy if exists "cheers: family read" on public.cheers;
create policy "cheers: family read" on public.cheers for select to authenticated
  using (family_id = (select public.my_family()));
drop policy if exists "cheers: send own" on public.cheers;
create policy "cheers: send own" on public.cheers for insert to authenticated
  with check (
    from_user = (select auth.uid())
    and family_id = (select public.my_family())
    and public.in_my_family(to_user)
    and public.cheerable(to_user, day, habit_id)
  );
drop policy if exists "cheers: take back own" on public.cheers;
create policy "cheers: take back own" on public.cheers for delete to authenticated
  using (from_user = (select auth.uid()));
-- The receiver only marks cheers as seen.
drop policy if exists "cheers: receiver marks seen" on public.cheers;
create policy "cheers: receiver marks seen" on public.cheers for update to authenticated
  using (to_user = (select auth.uid())) with check (to_user = (select auth.uid()));
revoke update on public.cheers from authenticated;
grant update (seen_at) on public.cheers to authenticated;

do $$
begin
  if not exists (select 1 from pg_publication_tables where pubname = 'supabase_realtime' and schemaname = 'public' and tablename = 'cheers') then
    alter publication supabase_realtime add table public.cheers;
  end if;
end $$;

-- Leaving a family takes your cheers there with you, sent and received.
create or replace function public.cheers_member_left()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
  delete from public.cheers where family_id = old.family_id and (from_user = old.user_id or to_user = old.user_id);
  return old;
end;
$$;
revoke all on function public.cheers_member_left() from public, anon, authenticated;
drop trigger if exists cheers_member_left on public.family_members;
create trigger cheers_member_left after delete on public.family_members
  for each row execute function public.cheers_member_left();
