/*
 * Copyright (c) 2027 Ronova
 * IElevatedFs.aidl is part of Gryphonis.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package dev.ronova.gryphonis.shizuku;

import android.os.ParcelFileDescriptor;

interface IElevatedFs {
    String[] list(String path) = 1;
    String stat(String path) = 2;
    ParcelFileDescriptor open(String path, boolean write) = 3;
    boolean mkdirs(String path) = 4;
    boolean delete(String path) = 5;
    boolean rename(String from, String to) = 6;
    void destroy() = 16777114;
}
