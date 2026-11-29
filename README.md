# 🧩 btraas's patches

Patches for use with [Morphe](https://morphe.software).

## ❓ About

Patches for MyFitnessPal and more: the classic dashboard and diary, a configurable tab bar
and Today tab, hidden ads and premium promotions, and custom weekly goals.

These patches are not piracy and do not unlock paid features. They add customization and new
features that complement the apps as they are, for free and paid users alike.

Google sign-in in a patched MyFitnessPal needs [microG](https://morphe.software/microg)
(include the "GmsCore support" patch). Facebook sign-in cannot work in a patched app;
sign in with email and password instead.

### How to use these patches

Click the button below, or manually add this repo url to Morphe Manager: https://github.com/btraas/btraas-morphe-patches

<a href="https://morphe.software/add-source?github=btraas/btraas-morphe-patches">
  <img src=".github/assets/add-to-morphe.svg" alt="Add to Morphe" height="48">
</a>

## 🩹 Patches list

<!-- PATCHES_START -->

The patch list is added here with the first release.

<!-- PATCHES_END -->

### 🛠️ Building locally

- Run `./gradlew buildAndroid`
- The built patches .mpp file is found in `patches/build/libs/patches-*.mpp`
- Patch the mpp file using [Morphe-Desktop](https://github.com/MorpheApp/morphe-desktop)
  like any other patch bundle.

See the [Morphe documentation](https://github.com/MorpheApp/morphe-documentation) for more information.

Before declaring support for a new MyFitnessPal release, run the [runtime tests](tests/runtime/README.md).

## ⚠️ Disclaimer

These patches are provided as is, without warranty of any kind, for **educational and personal
use only**.

- **Use them only on apps you legally own.** They are for studying, accessibility tweaks and
  personal customization of software you already own or that is free. They are not a piracy
  tool: do not use them to obtain paid apps, subscriptions or content you have not licensed, and
  do not redistribute patched copies of anyone's apps
- **No apps are distributed here.** This repository holds patch source code and the scripts that
  build it. It hosts no APKs
- **Non-commercial project.** There are no paid tiers, no ads and nothing for sale. Do not sell
  these patches or patched apps, and be wary of anyone who does
- **Use at your own risk.** Modifying apps can violate their terms of service and may lead to
  account restrictions, bans, data loss or apps that no longer work. The authors accept no
  liability for any consequence of using these patches and give no guarantee that they work on
  any particular app or version
- **No affiliation.** This project is not affiliated with, endorsed by or connected to Google,
  MyFitnessPal, Morphe, ReVanced or any app developer. All trademarks belong to their respective owners
- **Takedown requests.** If you are a rights holder and believe something here infringes your
  rights, open an issue naming the exact file or patch and describing the concern. It will be
  reviewed promptly and in good faith

## 📜 License

btraas's patches are licensed under the [GNU General Public License v3.0](LICENSE), with
additional conditions under GPLv3 Section 7 inherited from Morphe:

- **Attribution (7b):** all original notices and disclaimers are preserved.
- **Name & branding (7c & 7e):** the **"Morphe"** name, logos, and trademarks are not used to
  brand this project, which is a third-party bundle *for use with* Morphe.

See [NOTICE](NOTICE) for the full conditions.

Includes code from [Morphe Patches](https://github.com/MorpheApp/morphe-patches), based on prior
work by [ReVanced](https://github.com/ReVanced). Changes and their dates are recorded in the Git history.
