using Microsoft.AspNetCore.Mvc;
using Microsoft.AspNetCore.Mvc.RazorPages;

public class IndexModel(IHttpClientFactory clients) : PageModel
{
    readonly HttpClient api = clients.CreateClient("catalog");
    const string Version = "?api-version=1.0";
    public record BrandRow(int Id, string Brand);
    public record TypeRow(int Id, string Type);
    public BrandRow[] Brands { get; private set; } = [];
    public TypeRow[] Types { get; private set; } = [];
    public Dictionary<int,string> Photos { get; } = new()
    {
        [4] = "Рюкзак", [1] = "Ботинки", [3] = "Маска", [9] = "Часы", [10] = "Шлем"
    };
    [TempData] public string? Notice { get; set; }
    [TempData] public int? ProductId { get; set; }
    [BindProperty(SupportsGet = true)] public int BrandId { get; set; }
    [BindProperty(SupportsGet = true)] public int TypeId { get; set; }
    public bool Online { get; private set; }

    public async Task OnGetAsync()
    {
        try
        {
            Brands = await api.GetFromJsonAsync<BrandRow[]>("catalogbrands" + Version) ?? [];
            Types = await api.GetFromJsonAsync<TypeRow[]>("catalogtypes" + Version) ?? [];
            Online = true;
        }
        catch (Exception e) when (e is HttpRequestException or TaskCanceledException)
        {
            ModelState.AddModelError("", "Каталог недоступен. Обновите страницу после запуска Catalog API.");
        }
    }

    public async Task<IActionResult> OnPostAsync(string operation, string? name, string? description,
        decimal price, int stock, int photo)
    {
        name = name?.Trim();
        if (string.IsNullOrEmpty(name) || name.Length > 100)
            return await Error("Укажите название длиной до 100 символов.");

        try
        {
            if (operation is "brand" or "type")
            {
                var brand = operation == "brand";
                using var response = await api.PostAsJsonAsync("catalog" + operation + "s" + Version,
                    new Dictionary<string,string> { [operation] = name });
                if (response.StatusCode == System.Net.HttpStatusCode.Conflict)
                    return await Error("Такое название уже есть в справочнике.");
                response.EnsureSuccessStatusCode();
                if (brand) BrandId = (await response.Content.ReadFromJsonAsync<BrandRow>())!.Id;
                else TypeId = (await response.Content.ReadFromJsonAsync<TypeRow>())!.Id;
                Notice = $"Добавлено в справочник — {name}";
            }
            else
            {
                if (operation != "item" || name.Length > 50 || BrandId < 1 || TypeId < 1 ||
                    price is <= 0 or > 999999 || decimal.Round(price, 2) != price ||
                    stock is < 1 or > 100000 || !Photos.ContainsKey(photo))
                    return await Error("Проверьте название, бренд, тип, цену, остаток и фото.");
                using var response = await api.PostAsJsonAsync("items" + Version, new
                {
                    name, description = description?.Trim() ?? "", price,
                    catalogBrandId = BrandId, catalogTypeId = TypeId,
                    availableStock = stock, maxStockThreshold = stock, pictureFileName = $"{photo}.webp"
                });
                response.EnsureSuccessStatusCode();
                ProductId = int.Parse(response.Headers.Location!.ToString().Split('/').Last());
                Notice = $"Товар № {ProductId} добавлен — {name}";
            }
            return RedirectToPage(new { BrandId, TypeId });
        }
        catch (Exception e) when (e is HttpRequestException or TaskCanceledException)
        {
            return await Error("Не удалось подтвердить сохранение. Проверьте каталог перед повторным запросом.");
        }
    }

    async Task<IActionResult> Error(string message)
    {
        await OnGetAsync();
        ModelState.AddModelError("", message);
        return Page();
    }
}
