-- Backfilled from the live database.

-- Messages can now be stickers; keep bodies a sane size.
alter table public.messages drop constraint messages_kind_check;
alter table public.messages add constraint messages_kind_check check (kind in ('text','image','checkin','sticker','todo'));
alter table public.messages add constraint messages_body_len check (char_length(body) <= 2000);

-- Day values (mood level, water ml) travel with the shared check-ins.
alter table public.shared_checkins add column value int;

-- Profiles get a last-seen time for "online" hints.
alter table public.profiles add column last_seen_at timestamptz;
alter table public.profiles add constraint profiles_name_len check (char_length(name) <= 20);
alter table public.families add constraint families_name_len check (char_length(name) <= 20);

-- Public to-dos: each person's to-dos marked "family can see".
create table public.shared_todos (
  user_id uuid not null references auth.users(id) on delete cascade,
  local_id bigint not null,
  family_id uuid not null references public.families(id) on delete cascade,
  title text not null check (char_length(title) <= 200),
  note text not null default '' check (char_length(note) <= 1000),
  day date,
  minute int check (minute between 0 and 1439),
  important boolean not null default false,
  done boolean not null default false,
  updated_at timestamptz not null default now(),
  primary key (user_id, local_id)
);
create index shared_todos_family_idx on public.shared_todos (family_id, done, day);
alter table public.shared_todos enable row level security;
create policy "todos: family read" on public.shared_todos for select to authenticated using (family_id = (select public.my_family()));
create policy "todos: write own" on public.shared_todos for insert to authenticated
  with check (user_id = (select auth.uid()) and family_id = (select public.my_family()));
create policy "todos: update own" on public.shared_todos for update to authenticated
  using (user_id = (select auth.uid())) with check (user_id = (select auth.uid()) and family_id = (select public.my_family()));
create policy "todos: delete own" on public.shared_todos for delete to authenticated using (user_id = (select auth.uid()));

-- Personal sticker collection; files live in the stickers bucket under the owner's folder.
create table public.stickers (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  path text not null,
  mime text not null default 'image/png',
  created_at timestamptz not null default now()
);
create index stickers_user_idx on public.stickers (user_id, created_at desc);
alter table public.stickers enable row level security;
create policy "stickers: own read" on public.stickers for select to authenticated using (user_id = (select auth.uid()));
create policy "stickers: own add" on public.stickers for insert to authenticated with check (user_id = (select auth.uid()));
create policy "stickers: own remove" on public.stickers for delete to authenticated using (user_id = (select auth.uid()));

insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('stickers', 'stickers', false, 2097152, array['image/jpeg','image/png','image/webp','image/gif'])
on conflict (id) do nothing;
update storage.buckets set allowed_mime_types = array['image/jpeg','image/png','image/webp','image/gif'] where id = 'photos';

-- Sticker files are readable by any signed-in user (names are random), writable only in your own folder.
create policy "stickers: signed-in read" on storage.objects for select to authenticated using (bucket_id = 'stickers');
create policy "stickers: own upload" on storage.objects for insert to authenticated
  with check (bucket_id = 'stickers' and (storage.foldername(name))[1] = (select auth.uid())::text);
create policy "stickers: own delete" on storage.objects for delete to authenticated
  using (bucket_id = 'stickers' and owner = (select auth.uid()));

-- Live updates for chat, likes and the shared day.
alter publication supabase_realtime add table public.messages, public.likes, public.shared_checkins, public.shared_todos;

-- Covering indexes for foreign keys used in joins and cascades.
create index if not exists family_members_family_idx on public.family_members (family_id);
create index if not exists families_created_by_idx on public.families (created_by);
create index if not exists shared_checkins_family_idx2 on public.shared_checkins (family_id);
create index if not exists shared_todos_family_fk_idx on public.shared_todos (family_id);
