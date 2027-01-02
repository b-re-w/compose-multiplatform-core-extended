package org.thisisthepy.compose.designsystem

/**
 * The vocabulary a caller speaks to a design system.
 *
 * A caller names a role. The design system decides what it looks like. That direction is
 * the whole point: it is what lets a fourth design system be added without touching a
 * single widget, and what stops Cupertino and Fluent from becoming skins over Material.
 *
 * These deliberately mirror the renderer's protocol enums without importing them. Two
 * declarations of the same vocabulary is the price of this project being publishable on
 * its own, and the renderer owns the mapping between them.
 */
enum class ColorRole {
    Primary, OnPrimary,
    Secondary, OnSecondary,
    Surface, OnSurface,
    SurfaceVariant, OnSurfaceVariant,
    Background, OnBackground,
    Outline, OutlineVariant,
    Error, OnError,
    // The layer a panel is made of. Separate from Surface because Material 3 gives
    // Surface and Background one value on purpose, so a panel painted with Surface is
    // invisible there. This role is the one a caller can rely on to lift off the page,
    // and OnSurface is the ink that reads on it.
    SurfaceContainer,
    // The third accent and a quiet fill for each of the three.
    //
    // Two accents and a page say a button, a bar and a heading. They cannot say a grid of
    // tiles where the colour is the subject, a mood picker, or a panel of costs beside a
    // panel of totals. Those screens need fills that read as relatives, are not reading
    // surfaces, and are quiet enough for body text to sit on.
    //
    // A container is a colour of its own rather than its accent at low opacity: opacity
    // only means something once you know what is behind it, and a role has to answer
    // before anyone knows that. Each carries its own ink, held to the body-text bound.
    //
    // The three containers are not required to be told apart from each other. Material 3's
    // baseline primary and secondary containers are neighbouring tones of one palette. A
    // caller who needs three fills that separate at a glance uses the tertiary pair.
    Tertiary, OnTertiary,
    PrimaryContainer, OnPrimaryContainer,
    SecondaryContainer, OnSecondaryContainer,
    TertiaryContainer, OnTertiaryContainer,
    // What a highlighter paints code with, answered from each platform's own code editor:
    // fifteen syntax inks held to the body-text bound on SurfaceContainer, the panel a code
    // block sits on, and the diff inks with the line and word backgrounds they mark.
    // Material 3 and Deepin have no editor scheme, so theirs are derived from their own
    // base roles by a fixed rule.
    SyntaxKeyword, SyntaxString, SyntaxComment, SyntaxNumber, SyntaxConstant,
    SyntaxType, SyntaxFunction, SyntaxVariable, SyntaxProperty, SyntaxOperator,
    SyntaxPunctuation, SyntaxTag, SyntaxAttribute, SyntaxEscape, SyntaxMacro,
    DiffAdded, DiffRemoved, DiffModified,
    DiffAddedContainer, DiffRemovedContainer,
    DiffAddedEmphasis, DiffRemovedEmphasis,
    // The highlight behind a hovered or found range in a code editor. Unlike a container it
    // is see-through on purpose: it sits under text and a selection that must show through
    // it. Each system's accent at Code-OSS's 15 % (light) and 25 % (dark); Fluent takes
    // Code-OSS's own editor.hoverHighlightBackground.
    HoverHighlight,
    // The highlights behind a debugger's paused stack frame line and the frame it focuses,
    // see-through like HoverHighlight. Every system takes Code-OSS's own
    // editor.stackFrameHighlightBackground and editor.focusedStackFrameHighlightBackground.
    StackFrameHighlight, FocusedStackFrameHighlight,
}

enum class TypeRole {
    Display, Headline, Title, Subtitle,
    Body, BodyStrong, Label, Caption, Mono,
}

enum class ShapeRole { None, ExtraSmall, Small, Medium, Large, Full }

enum class SpaceRole { None, Xs, Sm, Md, Lg, Xl, Xxl }

/**
 * [Neutral] and [NeutralSecondary] are filled buttons that carry no accent in the fill, the
 * ink, the line or any pressed state. The second is a step apart from the first, for a key
 * beside it. Which of the two is lighter is the design system's answer.
 */
enum class ButtonVariant { Filled, Tonal, Outlined, Text, Operator, Neutral, NeutralSecondary }

/**
 * Which design system an implementation is.
 *
 * Apple has two entries because both of its languages are in use: Cupertino is the flat one
 * and LiquidGlass is what macOS 26 and iOS 26 draw.
 */
enum class DesignSystemId {
    Material3,
    Cupertino,
    Fluent,
    Gnome,
    Breeze,
    Deepin,
    LiquidGlass,
}

/**
 * Where a badge goes relative to the thing it marks.
 *
 * Material, Apple, Fluent, Breeze and Deepin hang a count over the top trailing corner of
 * an icon. GNOME sets it at the end of a sidebar row instead, beside what it counts. The
 * difference is where the mark is, not only how it looks, so it is a role and not a style.
 */
enum class BadgePlacement { Overlap, Trailing }

/**
 * How wide a place is, in the window size classes' terms: below 600 dp, below 840 dp, or
 * wider. A split pane asks this of its own width rather than the window's.
 */
enum class WidthClass { Compact, Medium, Expanded }

/**
 * How a split pane shows its side pane and its body: two columns, the side pane laid over
 * the body, or one pane at a time. Which one a width gets is the system's answer, so it is
 * a role rather than a style.
 */
enum class SplitPanePresentation { SideBySide, Overlay, Stacked }

/**
 * How a diagnostic is marked under the code it is about. Systems disagree: VS Code and Kate
 * draw a squiggle, Xcode a straight line, and most mark a hint more quietly than a problem.
 */
enum class UnderlineShape { Wavy, Straight, Dotted }

/** How bad a diagnostic is. */
enum class Severity { Error, Warning, Information, Hint }

/**
 * How long a transition takes, by what it means rather than in milliseconds. [Instant] is no
 * motion at all, which is also what a reader who asked for reduced motion gets.
 */
enum class MotionRole { Instant, Quick, Standard, Slow, Emphasized }

/**
 * How much of what is behind a surface shows through it, from most to least, and [Chrome] for
 * the bars of a window. A system without translucent materials answers with opaque fills that
 * keep the same order.
 */
enum class MaterialRole { Thin, Regular, Thick, Chrome }

/** How tall a window's own title bar is: the system's full height, or a plain compact one. */
enum class TitleBar { Normal, Simple }

/**
 * Where an application runs, as far as a design system's answer depends on it.
 *
 * Linux has three entries because the desktops there follow three different languages.
 */
enum class HostPlatform { Android, MacOs, Ios, Windows, LinuxGnome, LinuxKde, LinuxOther, Web, Unknown }

/** A closed set of icon meanings, so no system icon name is ever asked for. */
enum class IconRole {
    Back, Forward, Close, Search, Add, Check, Settings, More, Home, List, Inbox, Menu, History,
    Send, Mic, Image, Video, Library, Sidebar, Compose, Collapse, Lock, Favorite, Book, Play,
    Shuffle, ExpandMore, Person, Clock, Tune, Chat, Star, Bag, Bell, Share, Language,
    CompactOverlay, Calculator, Refresh, Delete, AttachFile, CalendarToday, Call, Camera,
    Download, Edit, Event, Error, FastForward, FavoriteOff, Folder, Help, Info, LocationOn,
    LockOpen, Mail, NotificationsOff, Pause, Payment, Phone, Print, Rewind, SkipNext,
    SkipPrevious, StarHalf, StarOff, Stop, Upload, Visibility, VisibilityOff, VolumeDown,
    VolumeMute, VolumeOff, VolumeUp, Warning, MoreVert, AccountCircle,
}
