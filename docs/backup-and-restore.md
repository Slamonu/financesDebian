# Backup and restore (Raspberry Pi)

How the production database on the Raspberry Pi is backed up, where the copies live, and how to restore one.
Tracked in #19.

## What is backed up

`pg_dump -Fc` of the `mywallet` database: every table, including the invoice files, which are stored in the
database as bytes (#16). A dump of the 24 MB database (December 2026) is a few tens of MB at most.

There are two kinds of backup:

| Kind | Made by | When | Where |
| --- | --- | --- | --- |
| Pre-deploy | `deploy/deploy.sh`, through `my-wallet-backup --pre-deploy <tag>` | before every new release starts (Flyway may migrate) | the USB stick, `pre-deploy/`, newest 10; on the microSD card (`/opt/my-wallet/backups/`) only if the stick is missing |
| Daily | `deploy/backup.sh` | every night (`my-wallet-backup.timer`, 03:17 ± 10 min, or at the next boot if the Pi was off) | the USB stick |

Both write straight to the stick, so backups add almost no writes to the microSD card: `pg_dump` streams into a
temporary file on the stick, which is checked and renamed there. The card only gets a dump when a release is
deployed while the stick is missing; the next nightly run copies any such dump to the stick, so the card is never
the only copy.

## Where the copies live

A USB stick in the Pi, formatted ext4 with the label `BACKUPS` and mounted at `/mnt/backups`. The stick is shared:
each app on the Pi gets its own folder there, and this one only ever touches `my-wallet/`:

```text
/mnt/backups/my-wallet/
  .my-wallet-backups                       marker file: proves the stick, not the microSD card, is mounted here
  daily/mywallet-20261212-031702.dump      one per night, kept until Sunday
  daily/mywallet-20261212-031702.dump.sha256
  weekly/…                                 one per Sunday, kept until the first Sunday of the month
  monthly/…                                one per first Sunday, kept until it is 13 months old (KEEP_MONTHS=12)
  pre-deploy/mywallet-before-build-12-20261206-131500.dump
                                           one per release, newest 10 (KEEP_PRE_DEPLOY)
```

How the copies roll up:

- **Sunday:** the night's copy goes to `weekly/` and the daily copies are deleted.
- **First Sunday of the month:** the night's copy goes to `monthly/` and the weekly and daily copies are deleted.
- If the Pi was off, or the backup failed, on a Sunday, the next successful backup takes its place. The very first
  backup is a monthly one, because there is none yet.
- Old copies are deleted only after the new one has been checked and is in its final folder.

So right after a first Sunday, the copies older than that night are the monthly ones and the newest 10 pre-deploy
ones: a mistake made in the last week of a month and noticed after that Sunday can only be undone from one of those.

Each copy has a `.sha256` file next to it, so a copy damaged on the stick can be detected before it is restored.

The script refuses to run when the marker file is missing. If the stick is unplugged or failed to mount,
`/mnt/backups` is just a folder on the microSD card, and writing there would silently fill the card
with copies that die with it.

Before each backup the script checks the free space on the stick. If there is less than `MIN_FREE_MB` (200 MB)
plus the size of the last dump, it deletes the oldest daily copies, one at a time, until there is room; it never
deletes the newest daily copy. If that is still not enough, the backup fails instead of writing a truncated file.

A dump is written to a temporary file, checked with `pg_restore --list` (a damaged or truncated dump fails this),
and only then renamed into place.

### What this protects against, and what it does not

- Protected: the microSD card failing or getting corrupted; a bad migration or a mistaken delete (restore last
  night's copy, or the copy taken before the release that broke things).
- **Not protected, by choice**: anything that takes out the whole Pi at once (power surge, theft, water), and the
  stick itself wearing out. Backups stay on the stick only: no copies are kept off the Pi (decided 2026-12-08, #19).

## One-time setup on the Pi

**Formatting erases everything on the stick.** Check with `lsblk -f` that `/dev/sda1` is the stick (in December
2026 it was the only `sda` device; the microSD card is `mmcblk0`).

```bash
# 1. Format the stick as ext4 and label it
sudo umount /dev/sda1 2>/dev/null || true
sudo mkfs.ext4 -L BACKUPS /dev/sda1

# 2. Mount it by label on every boot; "nofail" lets the Pi boot without the stick
sudo mkdir -p /mnt/backups
echo 'LABEL=BACKUPS /mnt/backups ext4 defaults,noatime,nofail,x-systemd.device-timeout=10s 0 2' \
  | sudo tee -a /etc/fstab
sudo systemctl daemon-reload
sudo mount /mnt/backups
mountpoint /mnt/backups   # must say it is a mountpoint before you go on

# 3. Make this app's folder, mark it and lock it down (dumps contain all your financial data)
sudo mkdir -p /mnt/backups/my-wallet
sudo touch /mnt/backups/my-wallet/.my-wallet-backups
sudo chmod 0700 /mnt/backups/my-wallet

# 4. Install the script and the timer. The Pi has no checkout of the repository, so first copy the files
#    from the PC, in the repository folder (PowerShell or Git Bash):
#      scp deploy/backup.sh deploy/deploy.sh deploy/my-wallet-backup.service deploy/my-wallet-backup.timer slamonu@raspberry:/tmp/
#    then, on the Pi (deploy.sh is reinstalled because it now backs up to the stick through my-wallet-backup):
sudo install -m 0755 /tmp/backup.sh /usr/local/bin/my-wallet-backup
sudo install -m 0755 /tmp/deploy.sh /usr/local/bin/my-wallet-deploy
sudo install -m 0644 /tmp/my-wallet-backup.service /tmp/my-wallet-backup.timer /etc/systemd/system/
sudo systemctl daemon-reload
sudo systemctl enable --now my-wallet-backup.timer

# 5. Take the first backup now and check it
sudo systemctl start my-wallet-backup.service
journalctl -u my-wallet-backup -n 20 --no-pager
sudo find /mnt/backups/my-wallet -name '*.dump' -ls
```

Pre-deploy dumps already on the card from before this setup are copied to the stick by the first nightly run; after
that they can be deleted with `sudo rm /opt/my-wallet/backups/*.dump`.

Settings can be changed in `/etc/my-wallet/backup.env` (see `deploy/backup.env.example`); without that file the
defaults above apply.

## Checking that backups run

```bash
systemctl list-timers my-wallet-backup.timer     # last and next run
systemctl status my-wallet-backup.service        # "failed" if the last backup failed
journalctl -u my-wallet-backup -n 50 --no-pager  # what it did
sudo find /mnt/backups/my-wallet -name '*.dump' -printf '%TY-%Tm-%Td %TH:%TM %s %P\n' | sort -r | head   # newest copies
```

A failed backup shows up in `systemctl --failed`.

## Testing a restore (does not touch the live database)

Restore a copy into a scratch database and compare row counts with the live one. Do this after the first backup
and from time to time afterwards; a backup that has never been restored is not known to work.

Only root can read the stick, so these commands open the dump as root and pipe it to `pg_restore`, which runs as
`postgres`. The checksum has to be checked from inside the dump's folder.

```bash
dump=$(sudo bash -c 'ls -t /mnt/backups/my-wallet/{daily,weekly,monthly}/*.dump 2>/dev/null | head -1')
sudo bash -c 'cd "$(dirname "$1")" && sha256sum --check "$(basename "$1").sha256"' _ "$dump"

sudo -u postgres createdb mywallet_restore_test
sudo cat "$dump" | sudo -u postgres pg_restore --dbname=mywallet_restore_test --exit-on-error

for t in $(sudo -u postgres psql -d mywallet -Atc "select tablename from pg_tables where schemaname = 'public' order by 1"); do
  live=$(sudo -u postgres psql -d mywallet -Atc "select count(*) from public.\"$t\"")
  restored=$(sudo -u postgres psql -d mywallet_restore_test -Atc "select count(*) from public.\"$t\"")
  printf '%-40s %8s %8s %s\n' "$t" "$live" "$restored" "$([ "$live" = "$restored" ] && echo ok || echo DIFFERENT)"
done

sudo -u postgres dropdb mywallet_restore_test
```

Counts can differ only by what was recorded in the app after the dump was taken.

## Restoring the live database

Use this when the data is wrong or lost. The current database is kept under another name until you are sure.

```bash
sudo find /mnt/backups/my-wallet -name '*.dump' | sort                # what there is
dump=/mnt/backups/my-wallet/daily/mywallet-YYYYMMDD-HHMMSS.dump      # the copy to restore
sudo bash -c 'cd "$(dirname "$1")" && sha256sum --check "$(basename "$1").sha256"' _ "$dump"   # must say OK

# 1. Stop the app, and the auto-deploy so it does not restart the app halfway
sudo systemctl stop my-wallet-deploy.timer my-wallet

# 2. Keep the current database, then create an empty one
sudo -u postgres psql -c "ALTER DATABASE mywallet RENAME TO mywallet_before_restore_$(date +%Y%m%d)"
sudo -u postgres createdb --owner=mywallet mywallet

# 3. Restore (as postgres, so tables keep their owner, mywallet)
sudo cat "$dump" | sudo -u postgres pg_restore --dbname=mywallet --exit-on-error

# 4. Start again and check
sudo systemctl start my-wallet my-wallet-deploy.timer
curl -fsS http://127.0.0.1:8080/actuator/health
```

Then open the app and check the data. If the restored copy is from an older release than the one installed,
Flyway migrates it forward on startup. Once you are sure, drop the kept database:

```bash
sudo -u postgres dropdb mywallet_before_restore_YYYYMMDD
```

To undo the restore instead: stop the app, drop `mywallet`, rename `mywallet_before_restore_YYYYMMDD` back to
`mywallet` and start the app.
