# Playing over a Private Network

A private network app connects your devices and your friends' devices as if they were on the same local network, over the internet and encrypted. Forge then works the way it does at home on one Wi-Fi: no port forwarding and no router settings.

> [!CAUTION]
> Forge cannot provide support for third-party software. Refer to each app's documentation for help with setting it up.

# Chapters
- [When to Use One](#when-to-use-one)
- [How It Works](#how-it-works)
- [Choosing an App](#choosing-an-app)
- [Setting Up Tailscale](#setting-up-tailscale)
- [Setting Up ZeroTier](#setting-up-zerotier)
- [Setting Up NetBird](#setting-up-netbird)
- [Security](#security)
- [Troubleshooting](#troubleshooting)

---

# When to Use One

After you host a game, the **Server URL** dialog checks your network. When it says players outside your network may not reach you, or cannot reach you directly, a private network app is usually the simplest fix. Common causes:

- **Carrier-grade NAT:** your internet provider shares one public address between customers. This is the norm on mobile data and common on fibre. No port forwarding can work here.
- **Two routers:** your own router sits behind the provider's router. Forwarding the port on both works too, see [Network Play](Network-Play.md#remote-network-setup).
- **A router you cannot change:** a shared house, a dorm or a hotel.

If port forwarding already works for you, you do not need any of this.

# How It Works

Each player installs the same app. The app gives every device an extra address on the private network, and devices on it reach each other directly, without opening any port on a router.

In Forge's **Server URL** dialog, the address on the private network is labelled with the app's name when Forge can tell which app it is, for example **Tailscale**, **ZeroTier** or **NetBird**, and **Private network** otherwise. Players join with that address and the port, for example `100.101.102.103:36743`.

A game you are already hosting does not need restarting after the app connects: press **Server URL** again and the address appears.

# Choosing an App

All three apps below have free plans for personal use, run on Windows, macOS, Linux, Android and iOS, and work with Forge as it is.

| App | Free plan | Who needs an account | What players can reach | Good to know |
|---|---|---|---|---|
| [Tailscale](https://tailscale.com/download) | Personal plan: 6 users, unlimited devices | Every player | Only the devices the host shares with them | Sharing one device keeps the rest of the host's network private |
| [ZeroTier](https://www.zerotier.com/download/) | 10 devices, 1 network | Only the host | Every device on the network | Players only install the app and enter the network ID. Phones count towards the 10 devices |
| [NetBird](https://netbird.io/) | 5 users and 100 devices, or self-hosted for free | Every player on the hosted plan | Every device in the account, unless access policies narrow it | Fully open source |

Plans change, so check each app's pricing page before you rely on a limit.

**Self-hosting:** [Headscale](https://github.com/juanfont/headscale) runs your own server for the Tailscale apps, and NetBird can be self-hosted completely. Both need a server with a public address, so they suit a community that wants to run its own.

# Setting Up Tailscale

1. Everyone installs [Tailscale](https://tailscale.com/download) and signs in. A free personal account is enough.
2. The host opens the [Tailscale admin console](https://login.tailscale.com/admin/machines), finds the device that runs Forge, opens its menu, chooses **Share** and invites each player.
3. Each player accepts the invite. The host's device then appears in their Tailscale app.
4. The host clicks **Host a Game**, opens **Server URL** and copies the **Tailscale** address, which starts with `100.`.
5. Players join with that address, for example `100.101.102.103:36743`.

# Setting Up ZeroTier

1. The host creates a free account on [ZeroTier Central](https://central.zerotier.com/), creates a network and copies its 16-character network ID.
2. Everyone installs [ZeroTier](https://www.zerotier.com/download/). Players do not need an account.
3. Every device joins the network ID. On desktop, click the ZeroTier icon in the menu bar or system tray, choose **Join New Network** and paste the ID.
4. The host authorises each device in the network's member list on ZeroTier Central.
5. The host clicks **Host a Game**, opens **Server URL** and copies the **ZeroTier** address. Players join with it.

The free plan has one network, and everyone on it can reach every device on it. Keep only the devices you play on in it.

# Setting Up NetBird

1. The host creates a free account at [netbird.io](https://netbird.io/) and invites each player to it, as described in [NetBird's documentation](https://docs.netbird.io/).
2. Everyone installs NetBird and signs in with their invited account.
3. The host clicks **Host a Game**, opens **Server URL** and copies the **NetBird** address. Players join with it.

# Security

- Traffic between devices on the private network is encrypted, and no port is opened on any router.
- Anyone on the private network can reach the devices on it. Share only the device that runs Forge where the app allows it, or keep a network just for playing.
- Disconnect the app, or remove players, when you are no longer playing together.

# Troubleshooting

- **No private network address in Server URL:** the app is not connected on the host. Open it, sign in, then press **Server URL** again.
- **Joining times out on a private network address:** the app is not running on the player's device, or the host has not shared the device, authorised the player or invited them yet.
- **Android:** only one VPN app can run at a time. Turn off any other VPN before connecting.
- **Port checks:** sites such as canyouseeme.org test port forwarding, not private networks, so they report the port as closed. That is expected.

Tailscale, ZeroTier and NetBird are trademarks of their respective owners. Forge is not affiliated with them.
