package com.activemind.intellij.pascal.lang

import com.intellij.openapi.util.IconLoader
import javax.swing.Icon

/**
 * Icons for Object Pascal.
 *
 * The platform picks `pascal_dark.svg` automatically under a dark theme — the `_dark`
 * suffix is a naming convention, not a separate registration.
 */
object PascalIcons {

    @JvmField
    val FILE: Icon = IconLoader.getIcon("/icons/pascal.svg", PascalIcons::class.java)
}
