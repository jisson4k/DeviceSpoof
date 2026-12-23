# Mirage LKM (review only, do not merge)

Kernel module `mirage_km` for one phone: **moto g54, 5.10.240-DragonHeart**, arm64,
APatch root. It is built out of tree in CI against the exact kernel source, config
and clang that the phone runs, and every imported symbol CRC is checked against
`ref/phone.symvers` (the export table extracted from the phone's own boot image).

This branch holds only the kernel module, its CI and its APatch zip template.
It does not contain or build the Android app.

## What the module does

* `/proc/mirage_km` (mode 0600) is the control node. Userspace writes the fake
  values and the on/off flag there and reads them back:

  ```
  echo 'model=Pixel 8; serial=1A2B3C4D5E; fingerprint=google/...; osrelease=5.10.240-DragonHeart-mirage; nodename=localhost; ostype=Linux; on' > /proc/mirage_km
  echo off > /proc/mirage_km      # restore the real values
  cat /proc/mirage_km
  ```

  Keys (the control-line contract the Mirage KM app's `KmBridge` writes):
  `model serial fingerprint osrelease nodename version ostype`, plus `machine`
  and the aliases `release` (= osrelease) and `sysname` (= ostype). Commands:
  `on`, `off`, `reset`. Tokens are split on `;` or newline. A field you leave
  out keeps its current value.

  `cat /proc/mirage_km` answers `state=on|off` and the same keys with the values
  the kernel is serving, for the app's status card.

  A write is checked before it is applied: an unknown key, a missing `=`, an
  over-long token or a bad osrelease rejects the WHOLE line with `-EINVAL` (and
  a `dmesg` warning), and the module keeps serving what it had (fail closed).

  An `osrelease=` value must start with `5.10.240-DragonHeart`. Any other value
  is refused, so `uname -r` always keeps the prefix the scripts check.

* With the flag on, the module rewrites the fields of `init_uts_ns.name`. That is
  the data the kernel itself returns for `uname(2)` and for
  `/proc/sys/kernel/{ostype,hostname,osrelease,version}` and `/proc/version`.
  `off` and `rmmod` restore the saved copy exactly.

* `model`, `serial` and `fingerprint` are kept in the module and served at
  `/proc/mirage_km` for userspace to read.

## Limit you must know (honest note)

Android properties (`getprop`, `ro.product.model`, `ro.serialno`, ...) are **not**
served by the kernel. `init` creates one shared anonymous mapping, and every
process reads the property area directly from memory, with no syscall. No kernel
function is on that path, so no kprobe, kretprobe or ftrace hook can see it, and
no exported symbol exists for it.

So, in plain words:

* `model`, `serial` and `fingerprint` are only **held** by the module and served
  at `/proc/mirage_km` for userspace to read. They do not change `getprop`.
* The real kernel-side spoof is `utsname`: `uname`, `/proc/version` and
  `/proc/sys/kernel/{ostype,hostname,osrelease,version}`.
* The change is **system-wide**, not per-app. Every process on the phone sees the
  same spoofed utsname while it is on.

## Release-field safety

A spoofed `release` (what `uname -r` shows) must not lock the owner out of
`ctl.sh load` / `unload` or wrongly trip the boot crash guard. Two layers keep
that safe:

1. The module refuses a `release=` value without the `5.10.240-DragonHeart`
   prefix, so the live release keeps the string the scripts test.
2. `customize.sh` writes the true release to `/data/adb/mirage_km/true_release` at
   install time, and `ctl.sh load` compares the kernel against that saved value
   (falling back to live `uname -r` only when the module is not loaded, so it
   cannot be spoofed at that moment). `ctl.sh unload` uses `/proc/modules` and the
   crash guard uses the `loading` marker, so neither reads `uname -r` at all.

That way load, unload, reinstall and the crash guard work with or without a
release spoof.

## Symbols used (all present in ref/phone.symvers)

`init_uts_ns` 0x34021ea3, `proc_create` 0x02de77b2, `proc_remove` 0xbf85d9da,
`single_open` 0x39c9e262, `single_release` 0x1527f66d, `seq_read` 0x50979117,
`seq_lseek` 0xb0a080db, `seq_printf` 0x08de96e8, `strscpy` 0xdd64e639,
`strncmp` 0x5a921311, `memcpy` 0x4829a47e, `mutex_lock` 0xeb9065d9,
`mutex_unlock` 0xe8b268ae,
`strncpy_from_user` 0x24428be5, `strlen`, `strcmp`, `strchr`, `memset`,
`module_layout` 0x09b9a5d7.

No syscall table patching, no read-only text writing, no kallsyms lookup, no
forced CRCs, no signing (MODULE_SIG is off on this kernel).

## CI

`.github/workflows/build.yml`:

1. clang r416183b (LineageOS prebuilt), kernel source
   `cyberknight777/dragonheart_kernel_motorola_cancunf` at `b61eab4add71`.
2. `kernel/dragonheart_defconfig` (the source config, not `/proc/config.gz`),
   DEBUG_INFO and LTO turned off, `olddefconfig`.
3. `make kernelrelease` must equal `5.10.240-DragonHeart`.
4. Build `vmlinux` + `modules_prepare`, copy `vmlinux.symvers` to `Module.symvers`,
   build `module/mirage_km.ko`.
5. vermagic must equal
   `5.10.240-DragonHeart SMP preempt mod_unload modversions aarch64`.
6. `tools/crccheck.py ref/phone.symvers out/vmlinux.symvers module/mirage_km.ko`
   is a hard gate: a missing or mismatched symbol fails the run.
7. Package the APatch zip and upload it as the `mirage_km-dragonheart` artifact.
   No release is created.

There is no emulator for this kernel. The CRC gate and the vermagic check are the
test.

## On the phone (owner)

```
su -c 'sh /data/adb/modules/mirage_km/ctl.sh load'   # then: open Mirage KM, apply a profile
su -c 'dmesg | grep -i mirage_km | tail -20'
su -c 'cat /proc/mirage_km'
su -c 'sh /data/adb/modules/mirage_km/ctl.sh status'   # saved vs live release
su -c 'sh /data/adb/modules/mirage_km/ctl.sh unload'   # works even while release is spoofed
```

The first load is manual (Action button or `ctl.sh load`). Boot auto-load is
opt-in: `ctl.sh autoload-on`, and it switches itself off after a crash (the
`loading` marker survives a reboot). Nothing is flashed; removing the module is
`rmmod mirage_km` or a reboot.
