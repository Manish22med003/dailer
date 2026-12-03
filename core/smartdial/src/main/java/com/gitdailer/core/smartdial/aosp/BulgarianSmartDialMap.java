/*
 * Copyright (C) 2017 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
/*
 * Modified by Git Dailer in 2026: imported via oxcened/opendialer (Apache-2.0) / AOSP Dialer;
 * package renamed, Android Context, Guava and androidx dependencies removed so the matcher runs
 * on the plain JVM, and the active language is supplied via CompositeSmartDialMap.setLanguage.
 */


package com.gitdailer.core.smartdial.aosp;

import java.util.HashMap;
import java.util.Optional;

/** A {@link SmartDialMap} for the Bulgarian alphabet. */
@SuppressWarnings("Guava")
final class BulgarianSmartDialMap extends SmartDialMap {

  private static BulgarianSmartDialMap instance;

  static BulgarianSmartDialMap getInstance() {
    if (instance == null) {
      instance = new BulgarianSmartDialMap();
    }

    return instance;
  }

  private BulgarianSmartDialMap() {}

  @Override
  Optional<Character> normalizeCharacter(char ch) {
    ch = Character.toLowerCase(ch);
    return isValidDialpadAlphabeticChar(ch) ? Optional.of(ch) : Optional.empty();
  }

  @Override
  HashMap<Character, Character> getCharToKeyMap() {
    return DialpadCharMappings.getCharToKeyMap("bul");
  }
}
