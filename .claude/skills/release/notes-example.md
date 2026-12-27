# Elevate Fitness v0.1.5

## ✨ New

**One-handed gestures on the watch.** On Wear OS 7 watches that support them (e.g. double pinch or wrist turn on Pixel Watch), you can now control the workout without touching the screen: complete a set, stop the timer, play or pause media, and confirm or cancel dialogs. A short hint shows which button the gesture will press.

**Live workout notification on the watch.** On Wear OS 7+, the ongoing workout now shows as a live notification on the watch, with the sets done and the rest timer.

## 🔧 Improvements

- **Redesigned exercise statistics.** The exercise stats screen is now organized into Overview, Progress, Volume and Rep ranges. It shows your last session, your best values, how much you improved over time, and how your working sets split between strength, hypertrophy and endurance rep ranges.
- **Better layouts on tablets and foldables.** Large screens make better use of the space: more screens use two panes, dialogs adapt to the window size, and the workout recap can be shown next to your history.
- **Smoother transitions** between screens.
- **Smarter heart-rate-based rest.** Smart rest now waits for your heart rate to settle and actually start dropping after a set before deciding you have recovered, so it no longer ends the rest too early. The new parameters can be tuned in the developer options.
- **Watch controls.** The workout and media screens were internally redesigned, with clearer previous/next exercise and track buttons.
- **Improved notifications.** The workout notification's status chip now shows useful text when you are not resting, and the exercise image updates as you move through the workout.

## 🐛 Fixes

- Fixed the watch not connecting after switching to a new phone.
- Fixed smart rest when doing several sets in a row without waking up the watch.
- Fixed an empty live notification at the start of a workout.
- On Android 17 with a Wear OS 7 watch, the workout no longer shows two notifications on the watch.
- Fixed the "now playing" media controls sometimes not showing.
- Fixed stale search suggestions in the exercise list.
- Fixed content being hidden behind system bars on some devices and configurations.
- Fixed an odd transition animation introduced in the previous version.
- Updated libraries and general cleanup.
