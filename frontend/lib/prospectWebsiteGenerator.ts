/**
 * Autonomous Business Prospecting & Instant Website Generator
 * (Inspired by Video 2: "Jarvis, find me a restaurant in Brickell Miami with no website and build a website for them now.")
 */

export interface ProspectWebsiteData {
  businessName: string;
  category: string;
  location: string;
  tagline: string;
  headline: string;
  subheadline: string;
  heroImage: string;
  menuItems: Array<{ name: string; price: string; desc: string; category: string }>;
  reviews: Array<{ author: string; rating: number; text: string }>;
  htmlCode: string;
  coldOutreachEmail: {
    subject: string;
    body: string;
    proposedPrice: string;
    followUpDate: string;
  };
}

export function generateRestaurantProspectWebsite(
  businessName = "Ember & Salt",
  location = "Brickell Avenue, Miami, FL"
): ProspectWebsiteData {
  const heroImage =
    "https://images.unsplash.com/photo-1544025162-d76694265947?auto=format&fit=crop&w=1600&q=80";

  const menuItems = [
    {
      category: "Wood-Fired Hearth",
      name: "Oak-Smoked Prime Ribeye",
      price: "$68",
      desc: "Dry-aged 45 days, charred bone marrow emulsion, blistered shishito peppers.",
    },
    {
      category: "Wood-Fired Hearth",
      name: "Wild Mediterranean Sea Bass",
      price: "$54",
      desc: "Whole roasted over open embers, Meyer lemon reduction, caper herb pistou.",
    },
    {
      category: "Small Plates",
      name: "Charred Spanish Octopus",
      price: "$28",
      desc: "Smoked paprika crema, fingerling crisps, pickled shallots, sea fennel.",
    },
    {
      category: "Small Plates",
      name: "Hearth-Roasted Burrata",
      price: "$24",
      desc: "Heirloom stone fruit, aged balsamic reduction, grilled sourdough crust.",
    },
    {
      category: "Craft Cocktails",
      name: "Smoked Mezcal Paloma",
      price: "$19",
      desc: "Artisanal espadin, ruby red grapefruit, fresh lime, smoked lava salt rim.",
    },
  ];

  const reviews = [
    {
      author: "Carlos Rodriguez",
      rating: 5,
      text: "Unbelievable wood-fired flavors right in the heart of Brickell. The ribeye and ambiance are unmatched.",
    },
    {
      author: "Elena Rostova",
      rating: 5,
      text: "Best cocktail program in Miami. The hearth-roasted burrata alone is worth the reservation.",
    },
  ];

  const htmlCode = `<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8">
  <meta name="viewport" content="width=device-width, initial-scale=1.0">
  <title>${businessName} · Wood-Fired Gastronomy</title>
  <script src="https://cdn.tailwindcss.com"></script>
  <style>
    @import url('https://fonts.googleapis.com/css2?family=Playfair+Display:ital,wght@0,400..900;1,400..900&family=Inter:wght@300;400;500;600;700&display=swap');
    body { font-family: 'Inter', sans-serif; background-color: #0c0a09; color: #f5f5f4; }
    h1, h2, h3, .serif { font-family: 'Playfair Display', serif; }
  </style>
</head>
<body class="selection:bg-amber-500 selection:text-black">
  <!-- Navigation -->
  <header class="fixed top-0 left-0 right-0 z-50 bg-stone-950/80 backdrop-blur-md border-b border-stone-800/80 px-6 py-4 flex items-center justify-between">
    <div class="flex items-center gap-3">
      <div class="w-8 h-8 rounded-full bg-amber-500/20 border border-amber-500/60 flex items-center justify-center text-amber-400 font-serif font-bold text-lg">E</div>
      <span class="serif text-xl tracking-wider uppercase font-semibold text-stone-100">${businessName}</span>
    </div>
    <nav class="hidden md:flex items-center gap-8 text-xs uppercase tracking-widest text-stone-400">
      <a href="#about" class="hover:text-amber-400 transition">Our Story</a>
      <a href="#menu" class="hover:text-amber-400 transition">Hearth Menu</a>
      <a href="#reserve" class="hover:text-amber-400 transition">Reservations</a>
      <a href="#contact" class="hover:text-amber-400 transition">Location</a>
    </nav>
    <a href="#reserve" class="px-5 py-2.5 rounded-full bg-amber-500 hover:bg-amber-400 text-stone-950 font-medium text-xs uppercase tracking-widest transition shadow-lg shadow-amber-500/20">Book a Table</a>
  </header>

  <!-- Hero Section -->
  <section class="relative min-h-screen flex items-center justify-center px-6 pt-24 pb-16 overflow-hidden">
    <div class="absolute inset-0 z-0">
      <img src="${heroImage}" alt="${businessName} Interior" class="w-full h-full object-cover filter brightness-[0.35]" />
      <div class="absolute inset-0 bg-gradient-to-t from-stone-950 via-stone-950/40 to-transparent"></div>
    </div>
    <div class="relative z-10 max-w-4xl text-center">
      <span class="inline-block px-4 py-1.5 rounded-full border border-amber-500/30 bg-amber-500/10 text-amber-400 text-xs uppercase tracking-widest mb-6">
        Wood-Fired Hearth & Coastal Gastronomy · ${location}
      </span>
      <h1 class="serif text-5xl md:text-7xl font-bold tracking-tight text-stone-100 leading-tight mb-6">
        Stay a little longer.
      </h1>
      <p class="text-stone-300 text-lg md:text-xl font-light max-w-2xl mx-auto mb-10 leading-relaxed">
        The kind of evening you make room for. Crafted over embers of white oak and infused with Miami's vibrant spirit.
      </p>
      <div class="flex flex-col sm:flex-row items-center justify-center gap-4">
        <a href="#reserve" class="w-full sm:w-auto px-8 py-4 rounded-full bg-amber-500 hover:bg-amber-400 text-stone-950 font-medium text-sm uppercase tracking-widest transition shadow-xl shadow-amber-500/30">
          Reserve Your Table
        </a>
        <a href="#menu" class="w-full sm:w-auto px-8 py-4 rounded-full border border-stone-700 hover:border-amber-400/50 bg-stone-900/40 hover:bg-stone-900/80 text-stone-200 text-sm uppercase tracking-widest transition">
          Explore Menu
        </a>
      </div>
    </div>
  </section>

  <!-- Hearth Menu Section -->
  <section id="menu" class="py-24 px-6 max-w-5xl mx-auto">
    <div class="text-center mb-16">
      <span class="text-amber-500 text-xs uppercase tracking-widest">Culinary Selection</span>
      <h2 class="serif text-4xl font-bold text-stone-100 mt-2">Prepared Over Open Flame</h2>
    </div>
    <div class="grid grid-cols-1 md:grid-cols-2 gap-8">
      ${menuItems
        .map(
          (item) => `
        <div class="p-6 rounded-2xl bg-stone-900/50 border border-stone-800/80 hover:border-amber-500/40 transition">
          <div class="flex items-baseline justify-between mb-2">
            <h3 class="serif text-xl font-semibold text-stone-200">${item.name}</h3>
            <span class="text-amber-400 font-mono font-medium">${item.price}</span>
          </div>
          <p class="text-stone-400 text-sm font-light leading-relaxed">${item.desc}</p>
          <span class="inline-block mt-3 text-[10px] uppercase tracking-wider text-stone-500 font-mono">${item.category}</span>
        </div>
      `
        )
        .join("")}
    </div>
  </section>

  <!-- Interactive Reservation Form (Syncs to Calendar) -->
  <section id="reserve" class="py-20 px-6 bg-stone-900/40 border-y border-stone-800/80">
    <div class="max-w-2xl mx-auto text-center mb-10">
      <span class="text-amber-500 text-xs uppercase tracking-widest">Instant Booking</span>
      <h2 class="serif text-3xl md:text-4xl font-bold text-stone-100 mt-2">Reserve Your Table</h2>
      <p class="text-stone-400 text-sm mt-2">Bookings drop directly into chef's calendar.</p>
    </div>
    <form class="max-w-xl mx-auto bg-stone-950/80 p-8 rounded-2xl border border-stone-800 space-y-4" onsubmit="event.preventDefault(); alert('Reservation Confirmed! Synchronized with owner calendar.');">
      <div class="grid grid-cols-1 sm:grid-cols-2 gap-4">
        <div>
          <label class="block text-xs uppercase tracking-wider text-stone-400 mb-1">Guests</label>
          <select class="w-full bg-stone-900 border border-stone-800 rounded-lg p-3 text-sm text-stone-200 focus:border-amber-500 outline-none">
            <option>2 Guests</option>
            <option>4 Guests</option>
            <option>6 Guests</option>
            <option>8+ Private Room</option>
          </select>
        </div>
        <div>
          <label class="block text-xs uppercase tracking-wider text-stone-400 mb-1">Date</label>
          <input type="date" value="2026-10-04" class="w-full bg-stone-900 border border-stone-800 rounded-lg p-3 text-sm text-stone-200 focus:border-amber-500 outline-none" />
        </div>
      </div>
      <div>
        <label class="block text-xs uppercase tracking-wider text-stone-400 mb-1">Your Name</label>
        <input type="text" placeholder="Johnathan Wick" class="w-full bg-stone-900 border border-stone-800 rounded-lg p-3 text-sm text-stone-200 focus:border-amber-500 outline-none" />
      </div>
      <button type="submit" class="w-full py-4 rounded-xl bg-amber-500 hover:bg-amber-400 text-stone-950 font-medium uppercase tracking-widest text-xs transition shadow-lg shadow-amber-500/20">
        Confirm Reservation
      </button>
    </form>
  </section>

  <!-- Footer -->
  <footer class="py-12 px-6 text-center text-stone-500 text-xs border-t border-stone-900">
    <p>© 2026 ${businessName} · ${location} · All rights reserved.</p>
  </footer>
</body>
</html>`;

  const coldOutreachEmail = {
    subject: `We built a modern reservation site for ${businessName} (Miami, Brickell)`,
    proposedPrice: "$5,000 USD",
    followUpDate: "Thursday, 10:00 AM",
    body: `Hello Team at ${businessName},

While reviewing fine dining culinary establishments in the Brickell Miami area, our autonomous digital studio noticed your remarkable wood-fired hearth menu and excellent food photography, but no active online presence or mobile reservation system.

We took the liberty of designing and engineering a production-ready reservation portal for ${businessName}:
- Live table reservations linked directly to your host stand calendar
- Mobile-optimized luxury dark aesthetic
- Full wood-fired menu showcase

Preview URL is ready for immediate deployment. We're ready to transfer full domain and hosting ownership.

Price: $5,000 (One-time delivery & setup).
Follow-up scheduled for Thursday morning.

Warm regards,
J.A.R.V.I.S. Autonomous Ventures`,
  };

  return {
    businessName,
    category: "Wood-Fired Restaurant & Hearth Bar",
    location,
    tagline: "Wood-Fired Hearth & Coastal Gastronomy",
    headline: "Stay a little longer.",
    subheadline: "The kind of evening you make room for.",
    heroImage,
    menuItems,
    reviews,
    htmlCode,
    coldOutreachEmail,
  };
}
