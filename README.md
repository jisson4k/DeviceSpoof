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
  echo 'model=Motorola moto g84 5G; serial=ZY22ABCDEF; on' > /proc/mirage_km
  echo off > /proc/mirage_km      # restore the real values
  cat /proc/mirage_km
  ```

  Keys: `sysname nodename release version machine model serial fingerprint`,
  plus the commands `on`, `off`, `reset`. Tokens are split on `;` or newline.

* With the flag on, the module rewrites the fields of `init_uts_ns.name`. That is
  the data the kernel itself returns for `uname(2)` and for
  `/proc/sys/kernel/{ostype,hostname,osrelease,version}` and `/proc/version`.
  `off` and `rmmod` restore the saved copy exactly.

* `model`, `serial` and `fingerprint` are kept in the module and served at
  `/proc/mirage_km` for userspace to read.

## Limit you must know

Android properties (`getprop`, `ro.product.model`, `ro.serialno`, ...) are **not**
served by the kernel. `init` creates one shared anonymous mapping, and every
process reads the property area directly from memory, with no syscall. No kernel
function is on that path, so no kprobe, kretprobe or ftrace hook can see it, and
no exported symbol exists for it. This module therefore spoofs what the kernel
really serves (utsname) and holds the rest.

## Symbols used (all present in ref/phone.symvers)

`init_uts_ns` 0x34021ea3, `proc_create` 0x02de77b2, `proc_remove` 0xbf85d9da,
`single_open` 0x39c9e262, `single_release` 0x1527f66d, `seq_read` 0x50979117,
`seq_lseek` 0xb0a080db, `seq_printf` 0x08de96e8, `strscpy` 0xdd64e639,
`memcpy` 0x4829a47e, `mutex_lock` 0xeb9065d9, `mutex_unlock` 0xe8b268ae,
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
su -c 'sh /data/adb/modules/mirage_km/ctl.sh load'
su -c 'dmesg | grep -i mirage_km | tail -20'
su -c 'cat /proc/mirage_km'
```

The first load is manual (Action button or `ctl.sh load`). Boot auto-load is
opt-in: `ctl.sh autoload-on`, and it switches itself off after a crash (the
`loading` marker survives a reboot). Nothing is flashed; removing the module is
`rmmod mirage_km` or a reboot.
