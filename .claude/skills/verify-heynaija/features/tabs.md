# Tabs

## Sub-features
Switching between Home, Search, Communities, Notifications and Profile. The Notifications badge.

## How to get to it (user POV)
The bar along the bottom. On iOS it's Apple's floating glass bar; on Android, Material's flat bar.

## Driving it with Maestro
`tapOn: "<label>"`. Home shows "Discover". Search shows "Find people by name or handle…". Communities shows "Find your set".

## Gotchas
On the Search screen, "Search" matches both the field (index 0) and the tab (index 1). The badge is a bare number, like "1", so don't assert on it.
