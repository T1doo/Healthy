-- Share posters: each poster with a QR code gets one random link token.
-- The token alone shows nothing. Only someone in the sharer's family can read the row (and then
-- the sharer's family-visible check-ins, through the existing shared_checkins rules). The sharer
-- can withdraw a link at any time; a withdrawn link reads as "not found" for everyone else.

create table if not exists public.share_links (
  -- 18 random characters from the app (about 104 bits), so links cannot be guessed.
  token text primary key check (token ~ '^[A-Za-z0-9]{16,64}$'),
  user_id uuid not null default auth.uid() references auth.users(id) on delete cascade,
  family_id uuid not null references public.families(id) on delete cascade,
  -- day | streak | week. Text, not an enum, so new poster kinds need no type change.
  kind text not null check (kind in ('day', 'streak', 'week')),
  -- The last day the poster covers, and how many days back it reaches.
  day date not null,
  days int not null default 1 check (days between 1 and 60),
  -- For streak posters about one item.
  habit_id text,
  title text not null default '' check (length(title) <= 80),
  revoked boolean not null default false,
  created_at timestamptz not null default now()
);

create index if not exists share_links_user_idx on public.share_links (user_id, created_at desc);
create index if not exists share_links_family_idx on public.share_links (family_id);

alter table public.share_links enable row level security;

-- Readable by the sharer, and by members of the sharer's family while the sharer is still in it
-- and the link is not withdrawn.
create policy "share_links: family read" on public.share_links for select to authenticated
  using (
    user_id = (select auth.uid())
    or (
      not revoked
      and family_id = (select public.my_family())
      and user_id in (select fm.user_id from public.family_members fm where fm.family_id = (select public.my_family()))
    )
  );

create policy "share_links: create own" on public.share_links for insert to authenticated
  with check (user_id = (select auth.uid()) and family_id = (select public.my_family()));

-- The sharer may only withdraw (or restore) a link; nothing else about it changes.
create policy "share_links: withdraw own" on public.share_links for update to authenticated
  using (user_id = (select auth.uid())) with check (user_id = (select auth.uid()));
revoke update on public.share_links from authenticated;
grant update (revoked) on public.share_links to authenticated;

create policy "share_links: delete own" on public.share_links for delete to authenticated
  using (user_id = (select auth.uid()));

grant select, insert, delete on public.share_links to authenticated;
revoke all on public.share_links from anon;
