/*
 * SPDX-License-Identifier: Apache-2.0
 *
 * Copyright 2015-2022 The original authors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.joshuasalcedo.swafx.ui.core.mdi;

// Copied from desktoppanefx-core (https://github.com/kordamp/desktoppanefx), Apache License 2.0.
// Changed for ModernFX: the package, Feather icons instead of Material Design, System.Logger.

/**
 * @author Sasha Alex Romanenko
 */
public class PositionOutOfBoundsException extends RuntimeException {
    public PositionOutOfBoundsException(String message) {
        super(message);
    }
}
