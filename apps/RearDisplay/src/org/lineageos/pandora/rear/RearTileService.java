/*
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.pandora.rear;

import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/** Quick Settings switch for the rear display. */
public class RearTileService extends TileService {

    @Override
    public void onStartListening() {
        refresh();
    }

    @Override
    public void onClick() {
        final RearController controller = controller();
        controller.setEnabled(!controller.isEnabled());
        refresh();
    }

    private RearController controller() {
        return ((RearApplication) getApplication()).getController();
    }

    private void refresh() {
        final Tile tile = getQsTile();
        if (tile == null) {
            return;
        }
        tile.setState(controller().isEnabled() ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.updateTile();
    }
}
