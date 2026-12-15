const providers = [
  {
    id: 'OpenLibrary',
    settingsKey: 'openLibrary',
    labelKey: 'metadata.providers.openLibrary',
  },
  {
    id: 'Amazon',
    settingsKey: 'amazon',
    labelKey: 'metadata.providers.amazon',
    hasOptions: true,
    supportsReviews: true,
    iconClass: 'pi-amazon',
  },
  {
    id: 'GoodReads',
    settingsKey: 'goodReads',
    labelKey: 'metadata.providers.goodReads',
    supportsReviews: true,
    iconPath: 'provider-icons/goodreads.svg',
  },
  {
    id: 'Google',
    settingsKey: 'google',
    labelKey: 'metadata.providers.google',
    hasOptions: true,
    iconPath: 'provider-icons/google.svg',
  },
  {
    id: 'Hardcover',
    settingsKey: 'hardcover',
    labelKey: 'metadata.providers.hardcover',
    hasOptions: true,
  },
  {
    id: 'Comicvine',
    settingsKey: 'comicvine',
    labelKey: 'metadata.providers.comicvine',
    hasOptions: true,
  },
  {
    id: 'Perrypedia',
    settingsKey: 'perrypedia',
    labelKey: 'metadata.providers.perrypedia',
  },
  {
    id: 'Douban',
    settingsKey: 'douban',
    labelKey: 'metadata.providers.douban',
    supportsReviews: true,
  },
  {
    id: 'Lubimyczytac',
    settingsKey: 'lubimyczytac',
    labelKey: 'metadata.providers.lubimyczytac',
  },
  {
    id: 'Ranobedb',
    settingsKey: 'ranobedb',
    labelKey: 'metadata.providers.ranobedb',
    hasOptions: true,
  },
  {
    id: 'Audible',
    settingsKey: 'audible',
    labelKey: 'metadata.providers.audible',
    hasOptions: true,
    iconPath: 'provider-icons/audible.svg',
  },
  {
    id: 'AppleBooks',
    settingsKey: 'appleBooks',
    labelKey: 'metadata.providers.appleBooks',
    hasOptions: true,
  },
] as const;

export type MetadataProviderId = typeof providers[number]['id'];

export interface MetadataProviderDescriptor {
  readonly id: MetadataProviderId;
  readonly settingsKey: Uncapitalize<MetadataProviderId>;
  readonly labelKey: string;
  readonly hasOptions?: boolean;
  readonly supportsReviews?: boolean;
  /** Bundled monochrome SVG under public/, rendered as a CSS mask. Preferred over iconClass. */
  readonly iconPath?: string;
  /** PrimeIcons class, for providers without a bundled SVG. Providers with neither show a generic book glyph. */
  readonly iconClass?: string;
}

export const METADATA_PROVIDER_LIST: readonly MetadataProviderDescriptor[] = providers;
