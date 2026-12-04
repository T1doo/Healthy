-- Hardening found in the 2026-12-04 bug hunt. Safe to run more than once.

-- 1. Leaving a family takes your shared day with you.
--    Before, a member who left (or moved to another family) kept showing in the old family's
--    group space: their shared check-ins, to-dos and read position still carried the old family id.
--    When the last member leaves, the family itself is removed, so nobody can later join an empty
--    family with an old invite code and read its history.
create or replace function public.on_member_left()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
  delete from public.shared_checkins where user_id = old.user_id and family_id = old.family_id;
  delete from public.shared_todos where user_id = old.user_id and family_id = old.family_id;
  delete from public.message_reads where user_id = old.user_id and family_id = old.family_id;
  if not exists (select 1 from public.family_members where family_id = old.family_id) then
    delete from public.families where id = old.family_id;
  end if;
  return old;
end;
$$;
revoke all on function public.on_member_left() from public, anon, authenticated;
drop trigger if exists member_left on public.family_members;
create trigger member_left after delete on public.family_members
  for each row execute function public.on_member_left();

-- 2. Making a check-in item private also hides its past check-ins.
--    A check-in's visibility is copied from its item when it is uploaded, so check-ins uploaded
--    while the item was family-visible stayed readable by the family after the item went private.
--    A deleted item's check-ins become private too.
create or replace function public.follow_habit_visibility()
returns trigger
language plpgsql
set search_path = ''
as $$
declare v text := case when new.deleted then 'private' else new.visibility end;
begin
  update public.sync_checkins
     set visibility = v
   where user_id = new.user_id
     and data->>'itemId' = new.id
     and visibility <> v;
  return null;
end;
$$;
revoke all on function public.follow_habit_visibility() from public, anon, authenticated;
drop trigger if exists habit_visibility on public.sync_habits;
create trigger habit_visibility after insert or update of visibility, deleted on public.sync_habits
  for each row execute function public.follow_habit_visibility();
create index if not exists sync_checkins_item_idx on public.sync_checkins (user_id, (data->>'itemId'));

-- 3. Personal sticker files: readable by you and your family only (was: any signed-in user, who
--    could list everyone's uploads). Stickers sent in the family chat still show for everyone in it.
drop policy if exists "stickers: signed-in read" on storage.objects;
drop policy if exists "stickers: own and family read" on storage.objects;
create policy "stickers: own and family read" on storage.objects for select to authenticated
  using (
    bucket_id = 'stickers'
    and (
      (storage.foldername(name))[1] = (select auth.uid())::text
      or (storage.foldername(name))[1] in (
        select m.user_id::text from public.family_members m where m.family_id = (select public.my_family())
      )
    )
  );

-- 4. Only the server speaks as 豚豚. Members could post a message of kind 'ai' or 'system'
--    straight through the API and it would show with 豚豚's avatar.
drop policy if exists "messages: post own" on public.messages;
create policy "messages: post own" on public.messages for insert to authenticated
  with check (
    user_id = (select auth.uid())
    and family_id = (select public.my_family())
    and kind not in ('ai', 'system')
  );

-- 5. Size limits, so one bad or hostile client cannot fill the free-tier database.
--    Generous: far above anything the app writes.
do $$
declare t text;
begin
  foreach t in array array['sync_habits', 'sync_checkins', 'sync_entries', 'sync_assistant', 'sync_settings', 'sync_memories'] loop
    execute format('alter table public.%I drop constraint if exists %I', t, t || '_data_size');
    execute format('alter table public.%I add constraint %I check (pg_column_size(data) <= 262144)', t, t || '_data_size');
    execute format('alter table public.%I drop constraint if exists %I', t, t || '_id_len');
    execute format('alter table public.%I add constraint %I check (char_length(id) <= 100)', t, t || '_id_len');
  end loop;
end $$;
alter table public.messages drop constraint if exists messages_meta_size;
alter table public.messages add constraint messages_meta_size check (pg_column_size(meta) <= 65536);
alter table public.shared_checkins drop constraint if exists shared_checkins_text_len;
alter table public.shared_checkins add constraint shared_checkins_text_len check (
  char_length(habit_id) <= 100 and char_length(name) <= 100 and char_length(icon) <= 100
  and char_length(color) <= 100 and char_length(note) <= 4000 and char_length(detail) <= 100
);
alter table public.profiles drop constraint if exists profiles_text_len;
alter table public.profiles add constraint profiles_text_len check (
  char_length(phone) <= 20 and char_length(color) <= 40 and char_length(avatar) <= 300
);

-- 6. 豚豚's daily limit resets at midnight China time, not at 8 am (UTC midnight).
create or replace function public.bump_ai_usage(uid uuid) returns int
language sql security definer set search_path = '' as $$
  insert into public.ai_usage (user_id, day, requests)
  values (uid, (now() at time zone 'Asia/Shanghai')::date, 1)
  on conflict (user_id, day) do update set requests = public.ai_usage.requests + 1
  returning requests
$$;
revoke execute on function public.bump_ai_usage(uuid) from public, anon, authenticated;
