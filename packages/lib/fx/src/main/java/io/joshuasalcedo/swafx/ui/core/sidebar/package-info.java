/// shadcn's Sidebar (the Base UI version, ui.shadcn.com/docs/components/base/sidebar): a side bar with the app's
/// main sections. One class per shadcn component, with its props as constructor arguments, properties and enums:
///
/// ```
/// SidebarProviderMfx                    state: open, openMobile, isMobile, state; Ctrl/Cmd+B
/// ├── SidebarMfx                        side, variant, collapsible
/// │   ├── SidebarHeaderMfx              (SidebarInputMfx, SidebarMenuMfx...)
/// │   ├── SidebarContentMfx             scrolls
/// │   │   └── SidebarGroupMfx
/// │   │       ├── SidebarGroupLabelMfx
/// │   │       ├── SidebarGroupActionMfx
/// │   │       └── SidebarGroupContentMfx
/// │   │           └── SidebarMenuMfx
/// │   │               └── SidebarMenuItemMfx
/// │   │                   ├── SidebarMenuButtonMfx      isActive, variant, size, tooltip
/// │   │                   ├── SidebarMenuActionMfx      showOnHover
/// │   │                   ├── SidebarMenuBadgeMfx
/// │   │                   └── SidebarMenuSubMfx
/// │   │                       └── SidebarMenuSubItemMfx
/// │   │                           └── SidebarMenuSubButtonMfx   size, isActive
/// │   ├── SidebarSeparatorMfx, SidebarMenuSkeletonMfx (showIcon)
/// │   ├── SidebarFooterMfx
/// │   └── SidebarRailMfx
/// └── SidebarInsetMfx                   the page, with a SidebarTriggerMfx in it
/// ```
///
/// `useSidebar()` is [io.joshuasalcedo.swafx.ui.core.sidebar.SidebarProviderMfx#useSidebar(javafx.scene.Node)]. The
/// trigger, the rail, the shortcut and code all change the provider's one state.
///
/// Where it differs from shadcn:
/// - `render` / `asChild` has no equivalent: buttons are JavaFX buttons (`onAction` is the click), and a label or
///   button made into another component's trigger is done by passing it to that component (e.g. `CollapsibleMfx`).
/// - The `sidebar_state` cookie: none (shadcn writes it but never reads it back either). Persist
///   `onOpenChange` yourself and pass it as `defaultOpen`.
/// - `useIsMobile` reads the scene's width, not the browser window's (below 768px).
/// - `className` / `style` are style classes and the width properties (`--sidebar-width`...) on the provider.
/// - `dir` is JavaFX's node orientation.
/// - A menu button with no graphic shows nothing but its tooltip in icon mode (shadcn shows the clipped text).
/// - Tooltips open to the right of the button (to the left for a right sidebar) without collision handling.
/// - A right sidebar goes after the inset in the provider, as in shadcn's markup; the provider doesn't reorder.
@NullMarked
package io.joshuasalcedo.swafx.ui.core.sidebar;

import org.jspecify.annotations.NullMarked;
