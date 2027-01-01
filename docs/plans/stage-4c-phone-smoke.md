# Stage 4C on a phone: the smoke test still owed

Everything in Stage 4C has run only on the JVM, against a fake Health Connect (`docs/reports/stage-4c.md`). This is the
test on a real phone that turns "designed for" into "seen". About 30 minutes. Android 14 or later, a debug build
(`com.robert4lyf.hypershop.debug`), the system's Health Connect (Settings › Security & privacy › Privacy controls ›
Health Connect, or Settings › Health Connect).

Use made-up meals ("Test soup", 400 kcal). To see what Health Connect holds: Health Connect › Data and access ›
Nutrition › See all entries; an entry's app is shown beside it. Where a step says "read back", any Health Connect
reader will do (Google's Health Connect Toolbox, or BangGym's reader once it exists).

Write down the phone, its Android version and the build's `git describe` with the results.

## A. Off until turned on

1. Fresh install. Log a meal (Recipes › knife and fork › + › Something else › "Before", 100 kcal).
   **Expect:** nothing in Health Connect; HyperShop is not listed under App permissions (or has nothing allowed).
2. Settings › Health Connect. **Expect:** the five lines of what is shared, the switch off, "Off. Nothing is shared.",
   and no permission screen shown by opening the page.

## B. The permission

3. Tap the switch. **Expect:** Health Connect's own permission screen, offering exactly one thing: write Nutrition.
   No read, no "all the time", no past data. *(If no screen appears at all, the Android 14 rationale alias is not
   being accepted: record that.)*
4. Cancel. **Expect:** switch off, "Not allowed, so nothing is shared."
5. Tap again, allow. **Expect:** "On. Up to date." Nothing in Health Connect yet ("Before" is not sent).
6. In Health Connect's page for HyperShop, tap the link that explains how the app uses data (if shown).
   **Expect:** HyperShop opens on Settings › Health Connect.

## C. One meal, one entry

7. Log "Test soup", 400 kcal, 1 portion, now. **Expect:** within a second or two, one Nutrition entry from HyperShop at
   that time: 400 kcal, no protein, carbohydrate, fat or fibre, no name. Its interval is one minute ending at the
   logged time.
8. Read back: `clientRecordId` is `hypershop.meal.1.<uuid>`, data origin `com.robert4lyf.hypershop.debug`, recording
   method manual, `endZoneOffset` the phone's current offset.
9. Open the meal, 2 portions, Save. **Expect:** the same entry, now 800 kcal; still one entry.
10. Change its time to yesterday 19:15. **Expect:** the one entry is now yesterday's.
11. Delete it. **Expect:** the entry is gone. Tap Undo. **Expect:** it is back.
12. Log a saved recipe with a full estimate ("About … kcal"). **Expect:** energy and whichever of the other four the
    card shows as whole; nothing for one the card calls partial or not known.
13. Log something with nothing known (no figures typed). **Expect:** no entry; the page says "1 meal not shared".
14. Log one at 00:00 today. **Expect:** Health Connect may list it under yesterday (it starts at 23:59); read back,
    its end is 00:00 today. *(This is the contract's reason for "go by the end".)*

## D. What the pages do not say (record exactly what happens)

15. **Reading back our own with the write permission only.** After step 7 the page must not show "HyperShop can't
    check what Health Connect holds here". If it does, the fallback is in use on this phone: say so, and steps 17
    and 20 will behave as the fallback describes.
16. **A version that is not higher.** Not reachable from the UI; covered if step 9 and 11 leave exactly one entry.
17. **A delete of an entry that is not there.** In Health Connect, delete the "Test soup" entry by hand. In HyperShop
    delete the meal. **Expect:** no error, "On. Up to date."
18. **Limits.** Log ten meals quickly. **Expect:** ten entries, no failure shown.

## E. Removed in Health Connect

19. Log "Keep out", 300 kcal. Delete its entry in Health Connect.
20. In HyperShop change it to 2 portions. **Expect:** it is not written again; the page says "1 entry removed in
    Health Connect. HyperShop won't write it again."

## F. Permission taken away

21. In Health Connect, turn HyperShop's Nutrition permission off. Log "No permission", 200 kcal.
    **Expect:** no entry; no permission screen appears on its own; the page says "On, but Health Connect doesn't let
    HyperShop write nutrition now" and offers "Allow again".
22. "Allow again", allow. **Expect:** the entry appears.

## G. Not while away, and after a failure

23. Log a meal, then at once press Home. Reopen after a minute. **Expect:** the entry is there (sent before leaving
    or on return); nothing was sent while HyperShop was not on screen (no way to see this but by the time of the
    page's "Last sent").
24. Force-stop HyperShop straight after tapping "Log" (as fast as you can). Reopen. **Expect:** exactly one entry for
    that meal.
25. Airplane mode changes nothing (Health Connect is on the phone): log a meal in airplane mode. **Expect:** an entry.

## H. Off, remove, start over

26. Turn the switch off. **Expect:** entries stay. Log "While off". **Expect:** no entry.
27. Change a meal that was shared. Turn the switch on. **Expect:** that entry is brought up to date; "While off" is
    still not there.
28. "Share earlier meals", the last 7 days. **Expect:** the count is right, and after "Share" the meals with figures
    that had no entry have one ("Before", "While off"); nothing that was there changed; "Keep out" stays out.
29. Add a Nutrition entry in another app or Health Connect's own test tool. "Remove from Health Connect", confirm.
    **Expect:** every HyperShop entry gone, the other app's untouched, the switch off.

## I. Restore and reinstall

30. Turn on, log "A". Settings › Back up to a file. Change "A" to 2 portions; log "B". Restore the backup.
    **Expect:** the switch is off and says it was turned off by the restore; Health Connect still has "A" at 2
    portions and "B".
31. Turn on. **Expect:** nothing changes in Health Connect. Change "A" to 3 portions. **Expect:** "A"'s entry is 3
    portions.
32. Uninstall. **Expect (record it):** whether HyperShop's entries stay in Health Connect. Reinstall, restore the
    backup. **Expect:** switch off. Turn on, change "A". **Expect:** one entry for "A", with the new figures.

## J. The rest of the app

33. A shop: add a recipe to the list, tick things, finish. Cook, freeze, take out. **Expect:** no new entry from any
    of it; only "Log" makes one.
34. TalkBack on the page: the switch is announced as a switch with its name and state, the status line is read when
    it changes, every button is reachable.
35. The release build (`com.robert4lyf.hypershop`), steps 3, 7 and 29: shrinking has not broken the client.

## What to send back

For each step: as expected, or what happened instead. For 15, 17 and 32 the plain fact either way: these decide
whether the fallback and the "removed there" rule work as designed on this phone.
