# FAQ

Short answers to what people ask most about Avertly, each with a link to the details where there are more.

## Does Avertly work on an iPhone?

No, Avertly is an Android app, for Android 8.0 and later. iPhones can get Home Assistant's critical notifications through the Companion app for iOS, which also sound on silent.

## Does it cost anything, or need an account?

No. Avertly is free and open source under the GPL 3.0. There is no Avertly server, no account and no analytics ([Privacy and security](../how-it-works/privacy.md)). Home Assistant Cloud isn't needed either.

## Does it need the internet?

Yes, like Home Assistant's notifications: alarms travel through Google's push service and the Companion app ([How an alarm reaches the device](../how-it-works/delivery.md)). So the device doesn't need to reach your Home Assistant directly to get an alarm, but both need an internet connection. Without Google, the Companion app's minimal version receives alarms over its own connection to Home Assistant ([Without Google Play services](manufacturers.md#without-google-play-services)).

## Is there a limit on how many alarms I can send?

The Companion app's push service allows 500 notifications per device and day. Avertly's alarms don't count toward it; only the plain notification Home Assistant sends when an alarm didn't arrive does. Users who aren't administrators may only send a few alarms in a short time, so nobody floods the house by mistake.

## Can Google read my alarms?

No. Each alarm is sealed with a key only your Home Assistant and Avertly on that device hold; Google and the Companion app see random-looking data.

## Does Avertly drain the battery?

No. It doesn't run in the background or keep a connection open; Android wakes it when an alarm comes in. Avertly needs the battery exemption so Android lets it start the alarm right away, not to run all the time.

## What happens if Home Assistant is down?

Then no alarm can be sent: Home Assistant decides when there is one. Alarms already ringing keep ringing on the devices. Avertly is no replacement for a smoke detector's own siren or a monitored alarm system: it adds a way to reach people.

## Can I use it with several Home Assistant instances?

Not yet; one app connects to one Home Assistant. It's an idea for later.

## Does it work on a watch or in the car?

Not yet: Android Auto, Wear OS and Android TV are planned for later. Until then, alarms ring on the device itself. In the car, the alarm plays on the device's speaker, not the car's, and the car's music pauses.

## Can several people share a device, e.g. a wall tablet?

Yes. Sign Avertly on it in with one user, and turn off **Sync acknowledgements** on its device in Home Assistant, so it keeps ringing until someone acknowledges on the tablet itself ([A shared device](../setup/people-and-devices.md#a-shared-device)).

## Which languages does the app speak?

English, German and Polish. The texts of an alarm are what you write in Home Assistant.
