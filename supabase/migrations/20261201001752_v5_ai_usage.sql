-- Backfilled from the live database.

-- Per-user daily AI request counter, written only by the assistant function (service role).
create table public.ai_usage (
  user_id uuid not null references auth.users(id) on delete cascade,
  day date not null default current_date,
  requests int not null default 0,
  primary key (user_id, day)
);
alter table public.ai_usage enable row level security;
create policy "ai usage: own read" on public.ai_usage for select to authenticated using (user_id = (select auth.uid()));

create or replace function public.bump_ai_usage(uid uuid) returns int
language sql security definer set search_path = '' as $$
  insert into public.ai_usage (user_id, day, requests) values (uid, current_date, 1)
  on conflict (user_id, day) do update set requests = public.ai_usage.requests + 1
  returning requests
$$;
revoke execute on function public.bump_ai_usage(uuid) from public, anon, authenticated;
