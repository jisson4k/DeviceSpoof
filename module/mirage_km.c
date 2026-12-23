// SPDX-License-Identifier: GPL-2.0
/*
 * mirage_km - kernel-side device identity for the moto g54,
 *             5.10.240-DragonHeart (arm64, APatch, MODVERSIONS=y).
 *
 * What this module does:
 *   1. Serves a small control node /proc/mirage_km. Userspace writes the fake
 *      values and an on/off flag there; userspace can read them back.
 *   2. When it is switched on, it rewrites the fields of init_uts_ns.name
 *      (sysname, nodename, release, version, machine). That is what the kernel
 *      itself returns for uname(2), for /proc/sys/kernel/{ostype,hostname,
 *      osrelease,version} and for /proc/version. It is restored exactly on
 *      "off" and on rmmod.
 *
 * Only symbols that are exported on this phone (ref/phone.symvers) are used:
 *   init_uts_ns (0x34021ea3), proc_create, proc_remove, single_open,
 *   single_release, seq_read, seq_lseek, seq_printf, strscpy, strncmp, memcpy,
 *   memset, mutex_lock, mutex_unlock, strncpy_from_user.
 *
 * Safety: a "release=" override must keep the prefix 5.10.240-DragonHeart.
 * ctl.sh, customize.sh and the boot crash guard all check that prefix, so a
 * spoofed uname -r can never lock the owner out of load/unload or trip the
 * crash guard by accident. Anything else is refused with -EINVAL.
 *
 * Hard limit, on purpose: Android properties (getprop, ro.product.model,
 * ro.serialno, ...) are NOT served by the kernel. init puts them in a shared
 * anonymous mapping that every process reads directly, with no syscall. So no
 * kernel function is on that path and no kprobe can see it. This module spoofs
 * what the kernel really serves (utsname) and holds the rest so userspace can
 * read it from /proc/mirage_km.
 */

#define pr_fmt(fmt) "mirage_km: " fmt

#include <linux/kernel.h>
#include <linux/module.h>
#include <linux/init.h>
#include <linux/proc_fs.h>
#include <linux/seq_file.h>
#include <linux/uaccess.h>
#include <linux/utsname.h>
#include <linux/mutex.h>
#include <linux/string.h>

#define UTS_FIELD_LEN	65	/* sizeof(struct new_utsname field) */
#define MODEL_LEN	65
#define SERIAL_LEN	128
#define FP_LEN		256
#define INBUF_MAX	2048

/* Every release override must keep this prefix; see the header comment. */
#define MIRAGE_KREL	"5.10.240-DragonHeart"

struct mirage_state {
	bool enabled;
	bool saved;
	struct new_utsname original;
	/* Overrides into init_uts_ns. An empty string leaves the real value. */
	char sysname[UTS_FIELD_LEN];
	char nodename[UTS_FIELD_LEN];
	char release[UTS_FIELD_LEN];
	char version[UTS_FIELD_LEN];
	char machine[UTS_FIELD_LEN];
	/* Served to userspace only; no kernel consumer on this phone. */
	char model[MODEL_LEN];
	char serial[SERIAL_LEN];
	char fingerprint[FP_LEN];
};

static struct mirage_state st;
static DEFINE_MUTEX(st_lock);
static char write_buf[INBUF_MAX];	/* writers are serialised by st_lock */
static struct proc_dir_entry *mirage_pde;

static void mirage_snapshot_locked(void)
{
	if (!st.saved) {
		memcpy(&st.original, &init_uts_ns.name, sizeof(st.original));
		st.saved = true;
	}
}

/* All writes stay inside each char[65] field and keep the NUL. */
static void mirage_push_locked(void)
{
	struct new_utsname *u = &init_uts_ns.name;

	mirage_snapshot_locked();

	if (st.sysname[0])
		strscpy(u->sysname, st.sysname, sizeof(u->sysname));
	if (st.nodename[0])
		strscpy(u->nodename, st.nodename, sizeof(u->nodename));
	if (st.release[0])
		strscpy(u->release, st.release, sizeof(u->release));
	if (st.version[0])
		strscpy(u->version, st.version, sizeof(u->version));
	if (st.machine[0])
		strscpy(u->machine, st.machine, sizeof(u->machine));
}

static void mirage_restore_locked(void)
{
	if (st.saved) {
		memcpy(&init_uts_ns.name, &st.original, sizeof(st.original));
		st.saved = false;
	}
}

static int mirage_set(char *dst, size_t dstsz, const char *val)
{
	if (strlen(val) >= dstsz)
		return -EINVAL;
	memset(dst, 0, dstsz);
	strscpy(dst, val, dstsz);
	return 0;
}

/*
 * One token does one thing:
 *   on | off | reset | <key>=<value>
 * Keys (the app's KmBridge contract):
 *   model serial fingerprint osrelease nodename version ostype
 *   plus the utsname extras machine, and the aliases release (osrelease) and
 *   sysname (ostype), which older ctl.sh lines used.
 * Tokens are separated by ';' or newline.
 */
static int mirage_token(char *tok)
{
	char *val;

	if (!strcmp(tok, "on")) {
		st.enabled = true;
		mirage_push_locked();
		return 0;
	}
	if (!strcmp(tok, "off")) {
		st.enabled = false;
		mirage_restore_locked();
		return 0;
	}
	if (!strcmp(tok, "reset")) {
		st.enabled = false;
		mirage_restore_locked();
		memset(st.sysname, 0, UTS_FIELD_LEN);
		memset(st.nodename, 0, UTS_FIELD_LEN);
		memset(st.release, 0, UTS_FIELD_LEN);
		memset(st.version, 0, UTS_FIELD_LEN);
		memset(st.machine, 0, UTS_FIELD_LEN);
		memset(st.model, 0, MODEL_LEN);
		memset(st.serial, 0, SERIAL_LEN);
		memset(st.fingerprint, 0, FP_LEN);
		return 0;
	}

	val = strchr(tok, '=');
	if (!val)
		return -EINVAL;
	*val++ = '\0';

	if (!strcmp(tok, "ostype") || !strcmp(tok, "sysname"))
		return mirage_set(st.sysname, UTS_FIELD_LEN, val);
	if (!strcmp(tok, "nodename"))
		return mirage_set(st.nodename, UTS_FIELD_LEN, val);
	if (!strcmp(tok, "osrelease") || !strcmp(tok, "release")) {
		if (strncmp(val, MIRAGE_KREL, strlen(MIRAGE_KREL)) != 0) {
			pr_warn("osrelease=%s refused: must start with %s\n",
				val, MIRAGE_KREL);
			return -EINVAL;
		}
		return mirage_set(st.release, UTS_FIELD_LEN, val);
	}
	if (!strcmp(tok, "version"))
		return mirage_set(st.version, UTS_FIELD_LEN, val);
	if (!strcmp(tok, "machine"))
		return mirage_set(st.machine, UTS_FIELD_LEN, val);
	if (!strcmp(tok, "model"))
		return mirage_set(st.model, MODEL_LEN, val);
	if (!strcmp(tok, "serial"))
		return mirage_set(st.serial, SERIAL_LEN, val);
	if (!strcmp(tok, "fingerprint"))
		return mirage_set(st.fingerprint, FP_LEN, val);

	return -EINVAL;
}

typedef int (*mirage_tokfn)(char *tok);

/* Splits buf on ';' / newline and calls fn per token. Stops at the first error. */
static int mirage_walk(char *buf, size_t len, mirage_tokfn fn)
{
	size_t i = 0;

	for (;;) {
		size_t start = i, n;
		char tok[FP_LEN + 16];
		char *p;

		while (i < len && buf[i] != ';' && buf[i] != '\n' &&
		       buf[i] != '\r')
			i++;
		n = i - start;
		while (i < len && (buf[i] == ';' || buf[i] == '\n' ||
				   buf[i] == '\r'))
			i++;

		if (n) {
			if (n >= sizeof(tok))
				return -EINVAL;
			memcpy(tok, buf + start, n);
			tok[n] = '\0';
			p = tok;
			while (*p == ' ' || *p == '\t')
				p++;
			if (*p) {
				int err = fn(p);

				if (err)
					return err;
			}
		}
		if (i >= len)
			break;
	}
	return 0;
}

/*
 * Check pass: syntax, known keys, and the osrelease prefix. Nothing is applied
 * here, so one bad token rejects the whole write and the module keeps serving
 * what it had (fail closed).
 */
static int mirage_check_token(char *tok)
{
	char *val;

	if (!strcmp(tok, "on") || !strcmp(tok, "off") || !strcmp(tok, "reset"))
		return 0;

	val = strchr(tok, '=');
	if (!val)
		return -EINVAL;
	*val++ = '\0';

	if (!strcmp(tok, "model") || !strcmp(tok, "serial") ||
	    !strcmp(tok, "fingerprint") || !strcmp(tok, "nodename") ||
	    !strcmp(tok, "version") || !strcmp(tok, "ostype") ||
	    !strcmp(tok, "sysname") || !strcmp(tok, "machine"))
		return 0;

	if (!strcmp(tok, "osrelease") || !strcmp(tok, "release")) {
		if (strncmp(val, MIRAGE_KREL, strlen(MIRAGE_KREL)) != 0) {
			pr_warn("osrelease=%s refused: must start with %s\n",
				val, MIRAGE_KREL);
			return -EINVAL;
		}
		return 0;
	}

	pr_warn("unknown key refused\n");
	return -EINVAL;
}

static ssize_t mirage_write(struct file *file, const char __user *ubuf,
			    size_t count, loff_t *ppos)
{
	char *buf = write_buf;
	long len;
	int err;

	if (count == 0 || count >= INBUF_MAX)
		return -EINVAL;

	mutex_lock(&st_lock);
	memset(buf, 0, INBUF_MAX);
	len = strncpy_from_user(buf, ubuf, count);
	if (len < 0) {
		mutex_unlock(&st_lock);
		return len;
	}
	buf[count] = '\0';

	err = mirage_walk(buf, len, mirage_check_token);
	if (!err)
		err = mirage_walk(buf, len, mirage_token);
	mutex_unlock(&st_lock);

	if (err)
		return err;
	return count;
}

/* Read side: the same keys the app writes, plus state=on|off. */
static int mirage_show(struct seq_file *m, void *v)
{
	mutex_lock(&st_lock);
	seq_printf(m, "state=%s\n", st.enabled ? "on" : "off");
	seq_printf(m, "model=%s\n", st.model);
	seq_printf(m, "serial=%s\n", st.serial);
	seq_printf(m, "fingerprint=%s\n", st.fingerprint);
	seq_printf(m, "osrelease=%s\n", init_uts_ns.name.release);
	seq_printf(m, "nodename=%s\n", init_uts_ns.name.nodename);
	seq_printf(m, "version=%s\n", init_uts_ns.name.version);
	seq_printf(m, "ostype=%s\n", init_uts_ns.name.sysname);
	seq_printf(m, "machine=%s\n", init_uts_ns.name.machine);
	mutex_unlock(&st_lock);
	return 0;
}

static int mirage_open(struct inode *inode, struct file *file)
{
	return single_open(file, mirage_show, NULL);
}

static const struct proc_ops mirage_proc_ops = {
	.proc_open	= mirage_open,
	.proc_read	= seq_read,
	.proc_lseek	= seq_lseek,
	.proc_release	= single_release,
	.proc_write	= mirage_write,
};

static int __init mirage_init(void)
{
	memset(&st, 0, sizeof(st));

	mirage_pde = proc_create("mirage_km", 0600, NULL, &mirage_proc_ops);
	if (!mirage_pde) {
		pr_err("cannot create /proc/mirage_km\n");
		return -ENOMEM;
	}

	pr_info("loaded, control at /proc/mirage_km\n");
	return 0;
}

static void __exit mirage_exit(void)
{
	mutex_lock(&st_lock);
	st.enabled = false;
	mirage_restore_locked();
	mutex_unlock(&st_lock);

	proc_remove(mirage_pde);
	mirage_pde = NULL;
	pr_info("unloaded, utsname restored\n");
}

module_init(mirage_init);
module_exit(mirage_exit);

MODULE_LICENSE("GPL");
MODULE_DESCRIPTION("Mirage kernel device identity for 5.10.240-DragonHeart");
MODULE_AUTHOR("jisson4k");
MODULE_VERSION("0.1.1");
