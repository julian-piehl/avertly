# Home network and addresses

Alarms reach the device through the Companion app, wherever it is. Avertly itself talks to your Home Assistant directly as well: to report that an alarm arrived and who acknowledged it, to fetch details and to end alarms. For that it needs an address of your Home Assistant, and at home it should use the local one.

## The addresses

Avertly takes the addresses from your Home Assistant's settings (**Settings › System › Network**) and follows them when they change:

- **Local network:** used only on your home network, e.g. `http://192.168.1.2:8123`.
- **Internet:** used everywhere else, e.g. `https://ha.example.com`.
- **Home Assistant Link:** with Home Assistant Cloud, its remote address. It stands in for the internet address while Home Assistant has none of its own, and is tried last otherwise.

You can change an address for one device in the app under **Settings › Connection**; **Use Home Assistant's address** goes back.

Without an internet address, alarms still arrive away from home, but whether you acknowledged them only reaches Home Assistant once you're home again.

## Home network

Avertly uses the local address only on networks you mark as home, so your login never goes to a stranger's device on another network with the same local address. In **Settings › Connection › Home network**:

- **Wi-Fi networks:** the names of your home Wi-Fi networks. Android reveals the Wi-Fi name only with location access, and in the background only with **Allow all the time**. To allow only one access point, enter `BSSID:` followed by its address.
- **Ethernet connected:** counts as home, e.g. for a wall tablet on a cable.
- **VPN connected:** counts as home. Android doesn't tell which VPN is active, so any VPN counts, also one that doesn't lead home.

Only add networks that are yours: on a public Wi-Fi with the same name, Avertly would use the local address there.

## Unencrypted http

An address starting with `http://` is used only on your home network: anyone on another network could read your alarms and your login. If your only address is `http://`, Avertly therefore needs a home network to reach Home Assistant. With an `http://` address, **Settings › Connection** offers **Unencrypted connection (http)**: **Everywhere (not recommended)** uses it away from home too, after a warning. An `https://` address is the better way.

## When Home Assistant reports new addresses

After the setup, Avertly doesn't switch to new addresses by itself. It shows a notification, and you confirm the change in the app. Use the new addresses only if you changed them in Home Assistant; otherwise someone may be trying to send your login to another server.
