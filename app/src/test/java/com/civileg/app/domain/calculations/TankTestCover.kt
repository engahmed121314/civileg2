package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.TankCoverInputs
import com.civileg.app.domain.calculations.base.TankEnvironment
import com.civileg.app.domain.calculations.base.TankExposureClass

/**
 * The two cover conditions every tank test runs on, in one place so no caller can design a tank without them.
 *
 * A water tank is class 3 of Table 4-11 by the print's own item, and a full tank sits in the near-continuous wetting row
 * of Table 2-21. The engine refuses to design without both (it will not pick one for the user), so a call that forgets
 * them throws instead of producing a number, and the test that forgot it says so at the call site.
 */
val ECP_TEST_COVER = TankCoverInputs(
    TankExposureClass.THREE,
    TankEnvironment.NEAR_CONTINUOUS_WETTING
)
