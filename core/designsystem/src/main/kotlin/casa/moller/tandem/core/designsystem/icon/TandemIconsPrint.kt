package casa.moller.tandem.core.designsystem.icon

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import casa.moller.tandem.core.designsystem.R

// Printing a recipe (2026-12, forslag/skriv-ut), converted like the others in [TandemIcons]
// (Material Symbols Rounded, google/material-design-icons at the pinned commit in
// assets/licenses/NOTICE.txt, git blob hash checked on download 2026-12-08). Its own file so that
// lanes adding icons in parallel do not edit the same lines.

/** "Skriv ut eller spara som PDF". */
val TandemIcons.Print: ImageVector
    @Composable get() = ImageVector.vectorResource(R.drawable.tandem_ic_print)
