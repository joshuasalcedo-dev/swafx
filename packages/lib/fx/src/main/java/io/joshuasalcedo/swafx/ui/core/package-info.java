/// The shadcn-like building blocks, one package per component: button, input, card, dialog, table...
///
/// Composite controls own their semantic parts and expose those parts through typed accessors. Constructors may
/// accept replacement parts, while a no-argument constructor creates the component's empty default structure.
/// Components that share contextual state use a dedicated provider as their parent; leaf controls don't get an
/// artificial provider or child structure. JavaFX controls keep their native superclass, so this is a shared API
/// convention rather than one forced inheritance base class.
@NullMarked
package io.joshuasalcedo.swafx.ui.core;

import org.jspecify.annotations.NullMarked;
