using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Media;
using Microsoft.UI.Xaml.Media.Imaging;

namespace Nimbeat.Lab.Ui;

internal sealed record RowData(string Title, string Subtitle, string Duration, string? Cover);

/// <summary>
/// Una lista de canciones de cualquier largo: solo existen las filas que se ven, y al desplazarse se reutilizan.
/// </summary>
internal sealed partial class SongRows : UserControl
{
    private readonly Scheme scheme;
    private readonly Func<int, RowData> data;
    private readonly Action<int> click;
    private readonly ItemsRepeater repeater;
    private readonly Dictionary<string, BitmapImage> covers = [];

    public ScrollViewer Scroller { get; }

    public SongRows(Scheme scheme, int count, Func<int, RowData> data, Action<int> click, Thickness padding)
    {
        (this.scheme, this.data, this.click) = (scheme, data, click);
        repeater = new ItemsRepeater
        {
            Layout = new StackLayout { Spacing = 2 },
            ItemTemplate = new RowFactory(NewRow),
            // Los datos se piden por posición al preparar cada fila: aquí solo importa cuántas son.
            ItemsSource = Enumerable.Repeat("", count).ToList(),
            Margin = padding,
            VerticalCacheLength = 1,
        };
        repeater.ElementPrepared += (_, e) => ((Row)((Button)e.Element).Tag).Show(e.Index, this);
        Scroller = new ScrollViewer { Content = repeater, HorizontalScrollMode = ScrollMode.Disabled, VerticalScrollBarVisibility = ScrollBarVisibility.Auto };
        Content = Scroller;
    }

    private Button NewRow()
    {
        var row = new Row(scheme);
        var b = Controls.Plain(scheme, row.Root, "", () => click(row.Index), 60, double.NaN);
        b.HorizontalAlignment = HorizontalAlignment.Stretch;
        b.HorizontalContentAlignment = HorizontalAlignment.Stretch;
        b.CornerRadius = new CornerRadius(14);
        b.Padding = new Thickness(8, 0, 12, 0);
        ToolTipService.SetToolTip(b, null);
        b.Tag = row;
        row.Button = b;
        return b;
    }

    private BitmapImage CoverOf(string path)
    {
        if (!covers.TryGetValue(path, out var image))
            covers[path] = image = new BitmapImage(new Uri(path)) { DecodePixelType = DecodePixelType.Logical, DecodePixelWidth = 44 };
        return image;
    }

    private sealed class Row
    {
        private readonly TextBlock title, subtitle, duration;
        private readonly Border cover;
        private readonly ImageBrush image = new() { Stretch = Stretch.UniformToFill };
        public Grid Root { get; } = new() { ColumnSpacing = 12 };
        public Button? Button { get; set; }
        public int Index { get; private set; }

        public Row(Scheme s)
        {
            Root.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
            Root.ColumnDefinitions.Add(new ColumnDefinition());
            Root.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
            cover = new Border { Width = 44, Height = 44, CornerRadius = new CornerRadius(10), Background = s.Glass };
            title = Controls.Text("", 14.5, 700, s.Ink);
            subtitle = Controls.Text("", 12.5, 500, s.Muted);
            duration = Controls.Text("", 12.5, 500, s.Muted);
            duration.VerticalAlignment = VerticalAlignment.Center;
            var texts = new StackPanel { VerticalAlignment = VerticalAlignment.Center, Spacing = 2, Children = { title, subtitle } };
            Root.Children.Add(cover);
            Root.Children.Add(texts.At(column: 1));
            Root.Children.Add(duration.At(column: 2));
            cover.Tag = s;
        }

        public void Show(int index, SongRows list)
        {
            Index = index;
            var d = list.data(index);
            (title.Text, subtitle.Text, duration.Text) = (d.Title, d.Subtitle, d.Duration);
            if (d.Cover == null) cover.Background = ((Scheme)cover.Tag).Glass;
            else { image.ImageSource = list.CoverOf(d.Cover); cover.Background = image; }
            AutomationProperties.SetName(Button!, $"{d.Title}, {d.Subtitle}");
        }
    }

    private sealed partial class RowFactory(Func<Button> create) : IElementFactory
    {
        private readonly Stack<UIElement> free = new();
        public UIElement GetElement(ElementFactoryGetArgs args) => free.TryPop(out var e) ? e : create();
        public void RecycleElement(ElementFactoryRecycleArgs args) => free.Push(args.Element);
    }
}
