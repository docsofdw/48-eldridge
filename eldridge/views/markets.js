/* Sample quotes for the ledger and the one-line day.
   This object is the data interface: replace it, or have a local script
   rewrite it, when a feed exists. Do not put a key or a token in this file.
   The figures are illustrative and are not a quote. */
window.ELDRIDGE_MARKETS = {
  asOf: "2026-12-10T07:40:00",
  source: "sample",
  quotes: [
    {
      symbol: "BTC",
      name: "Bitcoin",
      price: 97240,
      change: 0.012,
      series: [94.2, 95.1, 94.4, 96.0, 97.2, 96.4, 98.1, 97.6, 96.8, 98.4, 99.1, 97.2]
    },
    {
      symbol: "ETH",
      name: "Ether",
      price: 3640,
      change: -0.004,
      series: [3.72, 3.70, 3.68, 3.71, 3.66, 3.64, 3.69, 3.67, 3.62, 3.65, 3.63, 3.64]
    },
    {
      symbol: "SPX",
      name: "S&P 500",
      price: 6812,
      change: 0.003,
      series: [66.4, 66.8, 67.0, 66.6, 67.2, 67.4, 67.1, 67.6, 67.9, 67.5, 68.0, 68.1]
    }
  ]
};
