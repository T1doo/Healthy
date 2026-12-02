-- Backfilled from the live database (supabase_migrations.schema_migrations) so the repo
-- can rebuild the whole schema. Profiles, families, chat, likes, shared check-ins.

create table public.profiles (
  id uuid primary key references auth.users(id) on delete cascade,
  name text not null default '',
  phone text not null default '',
  color text not null default 'Water',
  created_at timestamptz not null default now()
);

create table public.families (
  id uuid primary key default gen_random_uuid(),
  name text not null,
  invite_code text not null unique,
  created_by uuid not null references auth.users(id) on delete cascade,
  created_at timestamptz not null default now()
);

create table public.family_members (
  family_id uuid not null references public.families(id) on delete cascade,
  user_id uuid not null unique references auth.users(id) on delete cascade,
  role text not null default 'member' check (role in ('owner','member')),
  joined_at timestamptz not null default now(),
  primary key (family_id, user_id)
);

create table public.messages (
  id bigint generated always as identity primary key,
  family_id uuid not null references public.families(id) on delete cascade,
  user_id uuid not null references auth.users(id) on delete cascade,
  kind text not null default 'text' check (kind in ('text','image','checkin')),
  body text not null default '',
  image_path text,
  meta jsonb not null default '{}'::jsonb,
  created_at timestamptz not null default now()
);
create index messages_family_id_idx on public.messages (family_id, id desc);
create index messages_user_id_idx on public.messages (user_id);

create table public.likes (
  message_id bigint not null references public.messages(id) on delete cascade,
  user_id uuid not null references auth.users(id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (message_id, user_id)
);
create index likes_user_id_idx on public.likes (user_id);

create table public.shared_checkins (
  user_id uuid not null references auth.users(id) on delete cascade,
  family_id uuid not null references public.families(id) on delete cascade,
  day date not null,
  habit_id text not null,
  name text not null default '',
  icon text not null default '',
  color text not null default '',
  count int not null default 0,
  target int not null default 1,
  note text not null default '',
  detail text not null default '',
  updated_at timestamptz not null default now(),
  primary key (user_id, day, habit_id)
);
create index shared_checkins_family_day_idx on public.shared_checkins (family_id, day);

-- The caller's family, used by the row rules below.
create or replace function public.my_family() returns uuid
language sql stable security definer set search_path = '' as $$
  select family_id from public.family_members where user_id = (select auth.uid())
$$;

alter table public.profiles enable row level security;
alter table public.families enable row level security;
alter table public.family_members enable row level security;
alter table public.messages enable row level security;
alter table public.likes enable row level security;
alter table public.shared_checkins enable row level security;

create policy "profiles: self and family read" on public.profiles for select to authenticated
  using (id = (select auth.uid()) or id in (select user_id from public.family_members where family_id = (select public.my_family())));
create policy "profiles: self insert" on public.profiles for insert to authenticated with check (id = (select auth.uid()));
create policy "profiles: self update" on public.profiles for update to authenticated using (id = (select auth.uid())) with check (id = (select auth.uid()));

create policy "families: members read" on public.families for select to authenticated using (id = (select public.my_family()));
create policy "families: owner rename" on public.families for update to authenticated
  using (id = (select public.my_family())) with check (id = (select public.my_family()));

create policy "members: family read" on public.family_members for select to authenticated using (family_id = (select public.my_family()));
create policy "members: leave" on public.family_members for delete to authenticated using (user_id = (select auth.uid()));

create policy "messages: family read" on public.messages for select to authenticated using (family_id = (select public.my_family()));
create policy "messages: post own" on public.messages for insert to authenticated
  with check (user_id = (select auth.uid()) and family_id = (select public.my_family()));
create policy "messages: delete own" on public.messages for delete to authenticated using (user_id = (select auth.uid()));

create policy "likes: family read" on public.likes for select to authenticated
  using (message_id in (select id from public.messages where family_id = (select public.my_family())));
create policy "likes: add own" on public.likes for insert to authenticated
  with check (user_id = (select auth.uid()) and message_id in (select id from public.messages where family_id = (select public.my_family())));
create policy "likes: remove own" on public.likes for delete to authenticated using (user_id = (select auth.uid()));

create policy "checkins: family read" on public.shared_checkins for select to authenticated using (family_id = (select public.my_family()));
create policy "checkins: write own" on public.shared_checkins for insert to authenticated
  with check (user_id = (select auth.uid()) and family_id = (select public.my_family()));
create policy "checkins: update own" on public.shared_checkins for update to authenticated
  using (user_id = (select auth.uid())) with check (user_id = (select auth.uid()) and family_id = (select public.my_family()));
create policy "checkins: delete own" on public.shared_checkins for delete to authenticated using (user_id = (select auth.uid()));

-- New accounts get a profile from the sign-up details.
create or replace function public.handle_new_user() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  insert into public.profiles (id, name, phone)
  values (new.id, coalesce(new.raw_user_meta_data->>'name', ''), coalesce(new.raw_user_meta_data->>'phone', ''))
  on conflict (id) do nothing;
  return new;
end $$;
create trigger on_auth_user_created after insert on auth.users
  for each row execute function public.handle_new_user();

-- Creating and joining go through these so invite codes stay private.
create or replace function public.create_family(family_name text) returns public.families
language plpgsql security definer set search_path = '' as $$
declare f public.families; code text;
begin
  if (select auth.uid()) is null then raise exception 'not signed in'; end if;
  if exists (select 1 from public.family_members where user_id = (select auth.uid())) then
    raise exception 'already in a family';
  end if;
  loop
    code := upper(substr(translate(encode(extensions.gen_random_bytes(6), 'base64'), '+/=0O1Il', ''), 1, 6));
    exit when length(code) = 6 and not exists (select 1 from public.families where invite_code = code);
  end loop;
  insert into public.families (name, invite_code, created_by)
    values (coalesce(nullif(trim(family_name), ''), '我们家'), code, (select auth.uid())) returning * into f;
  insert into public.family_members (family_id, user_id, role) values (f.id, (select auth.uid()), 'owner');
  return f;
end $$;

create or replace function public.join_family(code text) returns public.families
language plpgsql security definer set search_path = '' as $$
declare f public.families;
begin
  if (select auth.uid()) is null then raise exception 'not signed in'; end if;
  if exists (select 1 from public.family_members where user_id = (select auth.uid())) then
    raise exception 'already in a family';
  end if;
  select * into f from public.families where invite_code = upper(trim(code));
  if f.id is null then raise exception 'invite code not found'; end if;
  insert into public.family_members (family_id, user_id) values (f.id, (select auth.uid()));
  return f;
end $$;

revoke execute on function public.create_family(text) from public, anon;
revoke execute on function public.join_family(text) from public, anon;
revoke execute on function public.my_family() from public, anon;
revoke execute on function public.handle_new_user() from public, anon, authenticated;
grant execute on function public.create_family(text) to authenticated;
grant execute on function public.join_family(text) to authenticated;
grant execute on function public.my_family() to authenticated;

-- Family photos: private bucket, one folder per family.
insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('photos', 'photos', false, 5242880, array['image/jpeg','image/png','image/webp'])
on conflict (id) do nothing;

create policy "photos: family read" on storage.objects for select to authenticated
  using (bucket_id = 'photos' and (storage.foldername(name))[1] = (select public.my_family())::text);
create policy "photos: family upload" on storage.objects for insert to authenticated
  with check (bucket_id = 'photos' and (storage.foldername(name))[1] = (select public.my_family())::text);
create policy "photos: delete own" on storage.objects for delete to authenticated
  using (bucket_id = 'photos' and owner = (select auth.uid()));
