h1. Dreamlife

Dreamlife is an Android app for planning and daydreaming your dream life. It has different views for different parts of your life. Initially there will be two separate views.
- Visionboard for placing images and slogans of things users wants for their life.
- Journaling for users to write down their daily feelings and thoughts.
- YouTube channels for seeing newest videos from channels the users have added.

h2. Visionboard

Visionboard is a view that can be freely, easily and quickly panned and zoomed. User can pin images to the board, move them, rotate them and zoom them. User can add images from gallery or launch Gemini app so that user can use that to generate new image. User can also pin some predefined shapes and stamps. User can pin text elements and they can be rotated the same way.

h2. Journaling

Journaling is a view that show horizontally scrollable cards. Each card contains text the user has written. There is floting button the user can use to create new card.

In day mode the app shows one calendar day per page: journal entries as full text where text content can be scrolled vertically, and an empty state for days without entries. User can swipe left to move forward to the next day and swipe right to go back to the previous day — every calendar day is reachable, not only days with entries. Each card has also date and time when it has been created. The floating button creates a new entry for the day currently displayed (in week mode: for today).

The week mode shows all cards from the week zoomed out so that they fit into screen. When user taps a card, it zooms in and shows the card in day-view. Swiping left and right in week view will change the week. If there are weeks when there are no entries, swiping the cards will go the previous or next week when there is an entry. So there are 1 to 7 cards visible in the view.

There is also a calendar button. From there user can select date and application will show the journal entry/entries that day or week, depending which mode was active.

The text editor is quite simple. It allows adding text and emojis.

h2. YouTube channels

Users can add YouTube channels to the app. App will automatically check the latest videos from the channels that were added to the application. Videos from past week is enough. Clicking the videos will open YouTube application where users can watch the video.

h2. Data storage

Application stores all data locally in phone. User can export all data and then it can be saved to Google Drive. User can also import data from a file that is in Google Drive. Each object in all these views should have unique ID so that when restoring the data from Google Drive, it will overwrite exitsting data.

The local storage is probably SQLite or some other simple database format.

h2. App navigation

h3. UI style

Dreamlife uses Material 3 with a calm, immersive look that fits the daydreaming theme: soft surfaces, generous rounded corners (16-24 dp), gentle gradients and a muted pastel accent palette that works in both light and dark theme. Content is full-bleed so the visionboard and journal cards feel like an open canvas, and system bars use transparent colors with scrims. Typography follows the Material 3 type scale with a display style for headings. Motion is soft and springy (Material motion easing) to reinforce the relaxed mood of the app.

h3. Navigation structure

The app has three top-level destinations shown in a bottom navigation bar on phones (navigation rail on tablets and foldables):

- Visionboard (default landing view)
- Journaling
- YouTube

Each destination has its own top app bar with contextual actions, so the bottom bar only switches between views:

- Visionboard: full-screen pannable/zoomable canvas. The top app bar auto-hides while panning and contains actions for adding an image from the gallery, generating an image with Gemini, and pinning shapes, stamps and text.
- Journaling: top app bar with the day/week mode toggle and the calendar button. Horizontally swipeable cards with a floating action button for creating a new entry.
- YouTube: top app bar with an add-channel action. A list of the latest videos from added channels; tapping a video opens it in the YouTube app.

Data management (export/import to Google Drive) and settings live in the overflow menu of the top app bar, keeping the three main destinations focused on their content.

h2. Technical requirements

Drealife is an android app. Since it doesn't have any special API requirements, it supports Androids starting from Android 10. It will be written using Kotlin.

The app should dynamically switch between portrait and landscape modes.
