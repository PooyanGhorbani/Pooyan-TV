package com.pooyan.namakadetv;

import android.content.Context;

/** Single source of truth for resolving canonical page URLs and media kinds across all providers. */
final class TitleKindResolver {
    private TitleKindResolver() {}

    static final class Resolved {
        final String url;
        final String kind;
        Resolved(String url, String kind) {
            this.url = url;
            this.kind = kind;
        }
        boolean valid() { return !url.isEmpty() && !kind.isEmpty(); }
    }

    static String resolveKind(Context context, String rawUrl) {
        String addonKind = context == null ? "" : StremioAddonRepository.kindFor(context, rawUrl);
        return resolveKind(rawUrl, addonKind);
    }

    static String resolveKind(String rawUrl, String addonKind) {
        if (rawUrl == null || rawUrl.isEmpty()) return "";
        String kind = FarsiPlexUrlPolicy.mediaType(rawUrl);
        if (!kind.isEmpty()) return kind;
        kind=FarsiLandCatalog.kind(rawUrl);
        if(!kind.isEmpty())return kind;
        if (addonKind != null && !addonKind.isEmpty()) return addonKind;
        String movielandKind = MovielandCatalog.kind(rawUrl);
        if (!movielandKind.isEmpty()) return movielandKind;
        if (!ArchiveMoviesRepository.safePage(rawUrl).isEmpty()) return "movie";
        String namakade = NamakadeCatalog.safeUrl(rawUrl);
        if (!namakade.isEmpty()) {
            return namakade.contains("/episodes/") ? "episode"
                    : namakade.contains("/series") ? "series" : "movie";
        }
        return "";
    }

    static Resolved resolveFavorite(String rawUrl, String storedKind, String addonKind, boolean experimentalEnabled) {
        if (rawUrl == null || rawUrl.isEmpty()) return new Resolved("", "");
        String fl=FarsiLandCatalog.page(rawUrl);
        if(!fl.isEmpty())return new Resolved(fl,FarsiLandCatalog.kind(fl));
        String url = NamakadeCatalog.safeUrl(rawUrl);
        String kind = storedKind == null ? "" : storedKind;
        if (!url.isEmpty()) {
            if (kind.isEmpty()) {
                kind = url.contains("/episodes/") ? "episode" : url.contains("/series") ? "series" : "movie";
            }
            return new Resolved(url, kind);
        }
        if (addonKind != null && !addonKind.isEmpty()) {
            return new Resolved(rawUrl, addonKind);
        }
        String fp = FarsiPlexUrlPolicy.normalize(FarsiPlexUrlPolicy.SITE, rawUrl);
        if (!fp.isEmpty()) {
            return new Resolved(fp, FarsiPlexUrlPolicy.mediaType(fp));
        }
        String archive = ArchiveMoviesRepository.safePage(rawUrl);
        if (!archive.isEmpty()) {
            return new Resolved(archive, "movie");
        }
        if (experimentalEnabled) {
            String mlKind = MovielandCatalog.kind(rawUrl);
            if (!mlKind.isEmpty()) {
                return new Resolved(MovielandCatalog.BASE + MovielandCatalog.path(rawUrl), mlKind);
            }
        }
        return new Resolved("", "");
    }
}
