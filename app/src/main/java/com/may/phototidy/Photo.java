package com.may.phototidy;

import android.net.Uri;
import java.util.*;

final class Photo {
  Uri uri;
  Boolean dynamic;
  boolean changedSinceCache;
  String name, signature;
  long size, date, expires;
  int width, height;
  Similarity.Feature feature;

  double aspect() {
    return width > 0 && height > 0 ? (double) width / height : 1;
  }

  double quality() {
    return Similarity.quality(feature, (long) width * height);
  }

  static final class Group {
    final List<Photo> photos = new ArrayList<>();
    final Set<String> pending = new HashSet<>();
    Photo recommended;
    int page;

    void recommend() {
      photos.sort((a, b) -> Double.compare(b.quality(), a.quality()));
      recommended = photos.get(0);
      pending.clear();
    }

    void updateRecommendation() {
      if (!photos.isEmpty() && !photos.contains(recommended)) {
        recommended = Collections.max(photos, Comparator.comparingDouble(Photo::quality));
      }
    }

    void selectSuggestions() {
      updateRecommendation();
      pending.clear();
      for (Photo photo : photos) {
        if (photo != recommended) pending.add(photo.uri.toString());
      }
    }

    void toggle(Photo photo) {
      String key = photo.uri.toString();
      if (!pending.remove(key)) pending.add(key);
    }
  }
}
