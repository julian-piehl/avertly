# Home network and addresses

The app needs an address of your Home Assistant to talk to it directly, and at home it should use the local one. That way it reports that an alarm arrived and who acknowledged it, fetches details and ends alarms; the alarms themselves come through the Companion app, wherever the device is.

## The addresses

Avertly takes the addresses from your Home Assistant's settings (**Settings › System › Network**) and follows them when they change:

- **Local network:** used only on your home network, e.g. `http://192.168.1.2:8123`.
- **Internet:** used everywhere else, e.g. `https://ha.example.com`.
- **Home Assistant Link:** with Home Assistant Cloud, its remote address. It stands in for the internet address while Home Assistant has none of its own, and is tried last otherwise.

You can change an address for one device in the app under **Settings › Connection**; **Use Home Assistant's address** goes back.

Without an internet address, alarms still arrive away from home, but whether you acknowledged them only reaches Home Assistant once you're home again, and automations that wait for it wait until then. The setup and the home screen point this out. Enter an internet address in the app, under **Settings › Connection**, or set it in Home Assistant, which **Set it in Home Assistant** opens: then every app knows it. Home Assistant Cloud works too.

## Home network

Avertly uses the local address only on networks you mark as home, so your login never goes to a stranger's device on another network with the same local address. In **Settings › Connection › Home network**:

- **Wi-Fi networks:** the names of your home Wi-Fi networks. Android reveals the Wi-Fi name only with location access, and in the background only with **Allow all the time**. To allow only one access point, enter `BSSID:` followed by its address.
- **Ethernet connected:** counts as home, e.g. for a wall tablet on a cable.
- **VPN connected:** counts as home. Android doesn't tell which VPN is active, so any VPN counts, also one that doesn't lead home.

Without any home network, Avertly uses the local address only during the setup, on the network where it just reached Home Assistant.

Only add networks that are yours: on a public Wi-Fi with the same name, Avertly would use the local address there.

## Unencrypted http

An address starting with `http://` is used only on your home network: anyone on another network could read your alarms and your login. With an `http://` internet address, **Settings › Connection** offers **Unencrypted connection (http)**: **Everywhere (not recommended)** uses it away from home too, after a warning. The local address stays on your home network either way. An `https://` address is the better way.

## When Home Assistant reports new addresses

After the setup, Avertly doesn't switch to new addresses by itself. It shows a notification, and you confirm the change in the app. Use the new addresses only if you changed them in Home Assistant; otherwise someone may be trying to send your login to another server.
